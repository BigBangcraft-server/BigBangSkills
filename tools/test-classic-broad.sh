#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "$0")/.." && pwd)"
cd "$root"
scratch="$(mktemp -d -t bbs-classic-broad.XXXXXX)"
cleanup() {
    local in_use
    if [[ "$scratch" = "${TMPDIR:-/tmp}"/bbs-classic-broad.?????? && ! -L "$scratch" ]] &&
        command -v lsof >/dev/null && ! mountpoint -q "$scratch" &&
        ! in_use=$(lsof -t +D "$scratch" 2>&1) && [[ -z "$in_use" ]]; then
        rm -rf --one-file-system -- "$scratch"
    else
        echo "Diretório do teste mantido para inspeção em $scratch" >&2
    fi
}
trap cleanup EXIT
mkdir -p "$scratch/classes" "$scratch/data"
javac -J-Xmx128m -J-XX:ActiveProcessorCount=1 -proc:none -d "$scratch/classes" -sourcepath api/src/main/java:common/src/main/java tools/ClassicBroadProfileProbe.java
java -Xmx64m -XX:ActiveProcessorCount=1 -cp "$scratch/classes:common/src/main/resources" ClassicBroadProfileProbe docs/hml16-public-beta/config/bigbangskills "$scratch/data"
