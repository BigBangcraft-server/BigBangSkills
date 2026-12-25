#!/usr/bin/env bash
# Requires CLASSPATH with compiled API/common/persistence-sql, resources and SQLite.
set -eu
: "${CLASSPATH:?Set the test classpath}"
work=$(mktemp -d "${TMPDIR:-/tmp}/bbs-crash.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
javac -proc:none -J-Xmx128m -J-XX:ActiveProcessorCount=1 -d "$work" tools/CrashProbe.java
probe() {
    timeout 45s java -XX:ActiveProcessorCount=1 -Xmx128m -Djava.io.tmpdir="$work" -cp "$work:$CLASSPATH" CrashProbe "$@"
}
failed=0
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
