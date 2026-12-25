#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'find "$work" -depth -type f -name "*.class" -delete; find "$work" -depth -type d -empty -delete' EXIT
cp=common/build/classes/java/main:common/build/resources/main:api/build/classes/java/main
javac --release 21 -cp "$cp" -d "$work" tools/Audit.java persistence-sql/src/main/java/com/bigbangcraft/bigbangskills/persistence/KeyPolicy.java
java -Xmx128m -cp "$work:$cp" com.bigbangcraft.bigbangskills.persistence.Audit "$@"
