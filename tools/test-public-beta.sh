#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "$0")/.." && pwd)"
cd "$root"
scratch="$(mktemp -d -t bbs-public-beta.XXXXXX)"
trap 'rm -rf -- "$scratch"' EXIT
mkdir -p "$scratch/classes" "$scratch/data"
javac -J-Xmx128m -J-XX:ActiveProcessorCount=1 -proc:none -d "$scratch/classes" common/src/main/java/com/bigbangcraft/bigbangskills/common/config/PilotAccess.java tools/PilotAccessProbe.java
java -Xmx64m -XX:ActiveProcessorCount=1 -cp "$scratch/classes" PilotAccessProbe "$scratch/data"
python3 - "$@" <<'PY'
import json, pathlib, sys, zipfile
jar=pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else pathlib.Path('fabric/build/libs/bigbangskills-fabric-0.1.0-hml.15-public.jar')
with zipfile.ZipFile(jar) as z:
    assert 'bigbangskills-pilot.marker' not in z.namelist()
    meta=json.loads(z.read('fabric.mod.json'))
    assert meta['id']=='bigbangskills' and meta['version']=='0.1.0-hml.15-public'
p=pathlib.Path('docs/hml15-mining-pilot/config/bigbangskills')
def props(path):
    return dict(line.strip().split('=',1) for line in path.read_text().splitlines() if line.strip() and not line.lstrip().startswith('#'))
skills=props(p/'skills.properties')
enabled={k for k,v in skills.items() if k.startswith('skill.') and k.endswith('.enabled') and v=='true'}
assert enabled=={'skill.mining.enabled'}, enabled
abilities={k:v for k,v in skills.items() if k.startswith('skill.') and k.endswith('.abilities_enabled')}
assert len(abilities)==19 and set(abilities.values())=={'false'}
formula=props(p/'skills/formulas.properties')
assert all(float(formula[k])==0 for k in ('mining.double_drops_max_percent','mining.mother_lode_max_percent','mining.blast_bonus_drops_enabled'))
assert props(p/'pokemon.properties')['mode']=='off' and props(p/'keys.properties')['mode']=='OFF'
source=pathlib.Path('fabric/src/main/java/com/bigbangcraft/bigbangskills/fabric/FabricBootstrap.java').read_text()
assert 'Commands.literal("skills")' in source and 'ClassicGate.access().admits(p.getUUID())' in source
assert 'Commands.literal("skillsadmin").requires(source -> source.hasPermission(2)' in source
print('PASS public artifact and XP-only profile; command permission wiring checked statically')
PY
