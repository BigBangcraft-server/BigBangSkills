#!/usr/bin/env bash
set -euo pipefail
repo_dir="$(cd -- "$(dirname -- "$0")/.." && pwd)"
scratch="$(mktemp -d -t bbs-mining-profile.XXXXXX)"
trap 'rm -rf -- "$scratch"' EXIT
cd "$repo_dir"
mkdir -p "$scratch/classes"
javac -J-Xmx256m -J-XX:ActiveProcessorCount=1 -proc:none -d "$scratch/classes" \
  -sourcepath api/src/main/java:common/src/main/java tools/MiningProfileProbe.java
java -Xmx128m -XX:ActiveProcessorCount=1 -cp "$scratch/classes:common/src/main/resources" \
  MiningProfileProbe docs/hml15-mining-pilot/config/bigbangskills "$scratch/data"
