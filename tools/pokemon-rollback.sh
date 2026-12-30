#!/usr/bin/env bash
# Exercise the actual ledger classes in each JAR against one disposable SQLite file.
set -euo pipefail
if (( $# != 4 )); then
    echo "Usage: $0 previous.jar candidate.jar sqlite-jdbc.jar slf4j-api.jar" >&2
    exit 2
fi
probe="$(realpath "$(dirname "${BASH_SOURCE[0]}")/PokemonRollbackProbe.java")"
old="$(realpath -e "$1")"
new="$(realpath -e "$2")"
driver="$(realpath -e "$3"):$(realpath -e "$4")"
root="$(mktemp -d /tmp/bbs-rollback.XXXXXXXX)"
cleanup() {
    cd /
    local open
    if [[ "$root" =~ ^/tmp/bbs-rollback\.[a-zA-Z0-9]{8}$ && ! -L "$root" ]] && ! mountpoint -q "$root" \
            && command -v lsof >/dev/null && command -v findmnt >/dev/null \
            && ! open=$(lsof -t +D "$root" 2>&1) && [[ -z "$open" ]] \
            && ! findmnt -rn -o TARGET | grep -F -- "$root/" >/dev/null; then
        rm -rf --one-file-system -- "$root"
    else
        echo "Preserved test directory $root" >&2
    fi
}
trap cleanup EXIT
cd "$root"
for phase in before candidate rollback return; do
    jar="$old"
    if [[ "$phase" == candidate || "$phase" == return ]]; then jar="$new"; fi
    javac -proc:none -cp "$jar:$driver" -d . "$probe"
    java -ea -cp "$jar:$driver:." com.bigbangcraft.bigbangskills.fabric.pokemon.PokemonRollbackProbe "$phase"
done
