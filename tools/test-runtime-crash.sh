#!/usr/bin/env bash
# Requires CLASSPATH with compiled API/common/persistence-sql, resources and SQLite.
set -eu
: "${CLASSPATH:?Set the test classpath}"
work=$(mktemp -d "${TMPDIR:-/tmp}/bbs-crash.XXXXXXXX")
cleanup() {
    if [[ "$work" == "${TMPDIR:-/tmp}"/bbs-crash.???????? && ! -L "$work" ]] && ! mountpoint -q "$work" \
        && command -v lsof >/dev/null && [[ -z "$(lsof -t +D "$work" 2>&1 || test "$?" = 1 || echo error)" ]]; then
        rm -rf --one-file-system -- "$work"
    else
        echo "Confira o diretório de teste mantido em $work" >&2
    fi
}
trap cleanup EXIT
javac -proc:none -J-Xmx128m -J-XX:ActiveProcessorCount=1 -d "$work" tools/CrashProbe.java
scale=RETRO
probe() {
    timeout 45s java -Dbigbangskills.measure=true "-Dbigbangskills.scale=$scale" -XX:ActiveProcessorCount=1 -Xmx128m -Djava.io.tmpdir="$work" -cp "$work:$CLASSPATH" CrashProbe "$@"
}
failed=0
mkdir "$work/retro" "$work/split"
exitcode=0
scale=STANDARD probe "$work/retro" 0 retro-seed || exitcode=$?
test "$exitcode" = 72
probe "$work/retro" 34 retro-check
scale=STANDARD probe "$work/retro" 35 retro-check
probe "$work/retro" 36 retro-gain
exitcode=0
probe "$work/split" 0 split || exitcode=$?
test "$exitcode" = 72
probe "$work/split" 34 split-check
probe "$work/split" 240 split-check
for mode in before reject committed; do
    mkdir "$work/$mode"
    exitcode=0
    probe "$work/$mode" 0 "$mode" || exitcode=$?
    test "$exitcode" = 72
    expected=900
    probe "$work/$mode" 34 inspect false "$expected" || failed=1
    probe "$work/$mode" 240 inspect true "$expected" || failed=1
done
for mode in ordered volume; do
    mkdir "$work/$mode"
    probe "$work/$mode" 0 "$mode"
    probe "$work/$mode" 34 "$mode-check"
    probe "$work/$mode" 240 "$mode-check"
done
exit "$failed"
