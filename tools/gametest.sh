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
    if [[ -f "$lab/ticks.csv" ]]; then cp "$lab/ticks.csv" "$evidence/ticks.csv"; fi
    if [[ -f "$lab/cooldowns.csv" ]]; then cp "$lab/cooldowns.csv" "$evidence/cooldowns.csv"; fi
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
if [[ "${1:-}" = --measure ]]; then
    touch "$lab/measure-ticks"
    shift
fi
touch "$lab/server.properties" "$lab/disposable-sqlite"
if [[ "${1:-}" = --cooldowns ]]; then
    touch "$lab/measure-cooldowns"
    shift
fi
mkdir -p "$lab/config/bigbangskills/skills"
# The fishing scenario checks the base cod reward twice. A random treasure has its own XP.
factor=1
case "${1:-}" in
    --pve3) factor=3; shift ;;
    --pve10) factor=10; shift ;;
esac
echo "fishing.drops_enabled=false
experience.direct_pve_xp_multiplier=$factor" >"$lab/config/bigbangskills/skills.properties"
if [[ "${1:-}" = --limits ]]; then
    shift
    touch "$lab/drop-limits"
    cat >"$lab/config/bigbangskills/skills/formulas.properties" <<'PROPERTIES'
# scale=RETRO
mining.double_drops_silk_touch=0
mining.super_breaker_allow_triple_drops=0
mining.mother_lode_max_percent=0
herbalism.shroom_thumb_max_percent=100
combat.spears.momentum_max_percent=100
combat.spears.momentum_chance_rank_10=100
PROPERTIES
fi
echo 'bigbangskills:lab_iron_lance=spears' >"$lab/config/bigbangskills/skills/combat-weapons.properties"
/home/pedro/.local/bin/codex-minecraft --leve -- ./gradlew --no-daemon --max-workers=2 \
    -Dorg.gradle.jvmargs=-Xmx1100m "-P$property=${lab#*/}" ":$loader:runGametest" "$@" \
    2>&1 | tee "$evidence/gradle.log"
python3 - "$lab" <<'PY'
import csv, math, pathlib, sys, xml.etree.ElementTree as xml
lab = pathlib.Path(sys.argv[1])
cases = xml.parse(lab / "report.xml").findall(".//testcase")
expected = {
    "messages", "rankings", "gathering", "placedore", "stations", "taming", "salvageswap", "melee",
    "blockindex", "blockrestart", "blocktransfers", "combataccounting", "fishingandfalls", "projectiles",
    "repair", "teleport", "cooldownload", "readystrike", "miningspeed", "fortune", "fallroute", "mixedaxe",
    "closeranking", "arrowflight", "sessionboundary", "seeds", "pets", "terrain", "splitrecovery", "spears", "reloadgameplay",
}
if lab.parts[0] == "fabric": expected.add("fieldjourney")
found = {case.get("name", "").lower().split(".")[-1] for case in cases}
if not expected <= found or any(len(case) for case in cases):
    sys.exit("Relatório de GameTests incompleto ou com falhas")
print(f"{len(cases)} GameTests passaram")
if (lab / "measure-cooldowns").exists():
    with (lab / "cooldowns.csv").open() as stream:
        samples = [(int(row["seed"]), int(row["burst"]), int(row["sample"])) for row in csv.DictReader(stream)]
    if samples != [(n,b,r) for n in (10,500,1500) for b in (1,5,20) for r in range(1,101)]:
        sys.exit("Medição de recargas incompleta")
if (lab / "measure-ticks").exists():
    with (lab / "ticks.csv").open() as stream:
        samples = [{key: int(value) for key, value in row.items()} for row in csv.DictReader(stream)]
    if [s["marks"] for s in samples] != [load for load in (0, 1, 100) for _ in range(120)]:
        sys.exit("Medição de ticks incompleta")
    if any(a["tick"] >= b["tick"] for a, b in zip(samples, samples[1:])):
        sys.exit("Ticks duplicados ou fora de ordem")
    for load in (0, 1, 100):
        times = sorted(s["tick_ns"] / 1e6 for s in samples if s["marks"] == load)
        quantiles = [round(times[math.ceil(len(times)*p)-1], 4) for p in (0.5, 0.95, 0.99)]
        print(f"{load} marcas, tick p50/p95/p99 (ms) {quantiles}, acima de 50 ms {sum(t > 50 for t in times)}")
PY
