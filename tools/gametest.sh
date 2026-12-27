#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
loader=fabric
property=gameTestDir
if [[ "${1:-}" = neoforge ]]; then
    loader=neoforge
    property=neoGameTestDir
    shift
fi
mkdir -p "$loader/build"
lab=$(mktemp -d "$loader/build/skills-lab.XXXXXXXX")
evidence="$loader/build/${lab##*/}-results"
mkdir "$evidence"
cleanup() {
    if [[ -f "$lab/logs/latest.log" ]]; then cp "$lab/logs/latest.log" "$evidence/server.log"; fi
    if [[ -d "$lab/crash-reports" ]]; then cp -R "$lab/crash-reports" "$evidence/"; fi
    if [[ -f "$lab/report.xml" ]]; then cp "$lab/report.xml" "$evidence/report.xml"; fi
    echo "Evidências em $evidence"
    if [[ "$lab" = "$loader"/build/skills-lab.???????? && ! -L "$lab" ]] && command -v lsof >/dev/null \
        && ! mountpoint -q "$lab" && ! lsof -t +D "$lab" >"$evidence/open-files" 2>"$evidence/lsof.log" \
        && [[ ! -s "$evidence/open-files" && ! -s "$evidence/lsof.log" ]]; then
        rm -rf --one-file-system -- "$lab"
    else
        echo "Laboratório em uso ou caminho inesperado, mantido em $lab" >&2
    fi
}
trap cleanup EXIT
touch "$lab/server.properties"
mkdir -p "$lab/config/bigbangskills/skills"
echo 'minecraft:stick=spears' >"$lab/config/bigbangskills/skills/combat-weapons.properties"
/home/pedro/.local/bin/codex-minecraft --leve -- ./gradlew --no-daemon --max-workers=2 \
    -Dorg.gradle.jvmargs=-Xmx1100m "-P$property=${lab#*/}" ":$loader:runGametest" "$@" \
    2>&1 | tee "$evidence/gradle.log"
python3 - "$lab/report.xml" <<'PY'
import sys, xml.etree.ElementTree as xml
cases = xml.parse(sys.argv[1]).findall(".//testcase")
expected = {"messages", "rankings", "gathering", "placedore", "stations", "taming", "salvageswap", "melee",
            "fishingandfalls", "projectiles", "repair", "teleport"}
found = {case.get("name", "").lower().split(".")[-1] for case in cases}
if not expected <= found or any(len(case) for case in cases):
    sys.exit("Relatório de GameTests incompleto ou com falhas")
print(f"{len(cases)} GameTests passaram")
PY
