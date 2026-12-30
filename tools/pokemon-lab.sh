#!/usr/bin/env bash
# One launcher, one private network and an isolated directory for all processes.
set -euo pipefail
if (( $# < 3 )); then
    echo "Usage: $0 candidate.jar runtime mods [--case minimal --client-helper /path/helper.py ...]" >&2
    exit 2
fi
script=$(realpath -- "$(dirname -- "${BASH_SOURCE[0]}")/pokemon-fabric-lab.py")
results="$(dirname "$script")/../build"
mkdir -p "$results"
evidence=$(mktemp -d "$results/field-results.XXXXXXXX")
lab=$(mktemp -d /tmp/bbs-field.XXXXXXXX)
cleanup() {
    local rc=$?
    set +e
    echo "Evidências em $evidence"
    printf "%s\n" "$rc" >"$evidence/exit-code"
    if [[ ! "$lab" =~ ^/tmp/bbs-field\.[a-zA-Z0-9]{8}$ || -L "$lab" ]] || mountpoint -q "$lab"; then
        echo "Laboratório preservado por caminho inesperado $lab" >&2
        return
    fi
    shopt -s nullglob
    for dir in "$lab"/bbs-pokemon-lab-*; do
        [[ -d "$dir" && ! -L "$dir" ]] || continue
        for file in "$dir"/*.log "$dir"/*.png; do
            [[ -f "$file" && ! -L "$file" ]] && cp -- "$file" "$evidence/"
        done
        for log in "$dir"/*/server.log; do
            [[ -f "$log" && ! -L "$log" && ! -L "${log%/*}" ]] && cp -- "$log" "$evidence/$(basename "${log%/*}").log"
        done
        for report in "$dir"/*/crash-reports/crash-*.txt; do
            folder=${report%/*}
            [[ -f "$report" && ! -L "$report" && ! -L "$folder" && ! -L "${folder%/*}" ]] || continue
            cp -- "$report" "$evidence/$(basename "${folder%/*}")-$(basename "$report")"
        done
    done
    if command -v findmnt >/dev/null && command -v lsof >/dev/null && ! lsof -t +D "$lab" >"$evidence/open" 2>"$evidence/lsof.log" \
            && [[ ! -s "$evidence/open" && ! -s "$evidence/lsof.log" ]] \
            && ! findmnt -rn -o TARGET | grep -F -- "$lab/" >/dev/null; then
        rm -rf --one-file-system -- "$lab"
    else
        echo "Laboratório preservado para conferência $lab" >&2
    fi
}
trap cleanup EXIT
# Offline helpers can be archived with a literal home placeholder. Expand it only in our copy.
args=("$@")
for ((i=3; i+1<${#args[@]}; i++)); do
    if [[ ${args[i]} == --client-helper ]]; then
        python3 -B - "${args[i+1]}" "$lab/helper.py" <<'PYTHON'
from pathlib import Path
import sys
src = Path(sys.argv[1]).read_text()
Path(sys.argv[2]).write_text(src.replace("$HOME/Documents", str(Path.home() / "Documents")))
PYTHON
        args[i+1]="$lab/helper.py"
    fi
done
/home/pedro/.local/bin/codex-minecraft -- unshare --user --map-root-user --net bash -ec '
    ip link set lo up
    export TMPDIR="$1"
    shift
    exec python3 -B "$@"
' -- "$lab" "$script" "${args[@]}" 2>&1 | tee "$evidence/run.log"
