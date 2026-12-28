#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build
work=$(mktemp -d "$PWD/build/provenance.XXXXXXXX")
cleanup() {
    if [[ "$work" = "$PWD"/build/provenance.???????? && ! -L "$work" ]] && ! mountpoint -q "$work" \
        && command -v lsof >/dev/null && ! lsof -t +D "$work" >"$work.open" 2>"$work.errors" \
        && [[ ! -s "$work.open" && ! -s "$work.errors" ]]; then
        rm -rf --one-file-system -- "$work"
        rm -f -- "$work.open" "$work.errors"
    else
        echo "Verifique o laboratório mantido em $work" >&2
    fi
}
trap cleanup EXIT
src=common/src/main/java/com/bigbangcraft/bigbangskills/common/antiexploit
# Measure the monitor and distinguish caller and writer snapshots without shipping timers.
python3 - "$src/BlockProvenanceService.java" "$work/BlockProvenanceService.java" <<'PY'
import pathlib, sys
source = pathlib.Path(sys.argv[1]).read_text()
def replace(signature, wrapper):
    global source
    if source.count(signature) != 1:
        sys.exit("Atualize a sonda para a assinatura " + signature)
    source = source.replace(signature, wrapper)
replace("public synchronized void markPlaced(BlockKey key) {", """
    public long lockNs, waitNs, copies, callerNs, writerNs;
    private final Thread caller = Thread.currentThread();
    public synchronized void resetProbe() {
        lockNs = waitNs = copies = callerNs = writerNs = 0;
    }
    public void markPlaced(BlockKey key) {
        long before = System.nanoTime();
        synchronized (this) {
            long start = System.nanoTime();
            place(key);
            lockNs += System.nanoTime() - start;
            waitNs += start - before;
        }
    }
    private void place(BlockKey key) {""")
replace("private Snapshot snapshotLocked() {", """
    private Snapshot snapshotLocked() {
        long start = System.nanoTime();
        var result = copyForProbe();
        long duration = System.nanoTime() - start;
        copies++;
        if (Thread.currentThread() == caller) callerNs += duration;
        else writerNs += duration;
        return result;
    }
    private Snapshot copyForProbe() {""")
pathlib.Path(sys.argv[2]).write_text(source)
PY
javac --release 21 -proc:none -d "$work" "$src/BlockKey.java" "$work/BlockProvenanceService.java" tools/ProvenanceProbe.java
java -Xms128m -Xmx480m -XX:ActiveProcessorCount=2 -Djava.io.tmpdir="$work" -cp "$work" ProvenanceProbe "$work"
