#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "$0")/.." && pwd)"
cd "$root"
scratch="$(mktemp -d -t bbs-classic-broad.XXXXXX)"
trap 'rm -rf -- "$scratch"' EXIT
mkdir -p "$scratch/classes" "$scratch/data"
javac -J-Xmx128m -J-XX:ActiveProcessorCount=1 -proc:none -d "$scratch/classes" -sourcepath api/src/main/java:common/src/main/java tools/ClassicBroadProfileProbe.java
java -Xmx64m -XX:ActiveProcessorCount=1 -cp "$scratch/classes:common/src/main/resources" ClassicBroadProfileProbe docs/hml16-public-beta/config/bigbangskills "$scratch/data"
