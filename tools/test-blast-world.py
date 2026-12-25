#!/usr/bin/env python3
"""Compile each loader's world-selection statements against two sentinel worlds.

Only the world guard and the level binding are exercised here, not Minecraft's
event dispatch. Use the dedicated two-world test to verify native TNT ownership.
"""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
STUB = """
class WorldProbe {
    static class Level { int writes; }
    static class ServerLevel extends Level {}
    record Player(ServerLevel serverLevel) {}
    record PrimedTnt(Level level) {}
    record Explosion(Object source) { Object getDirectSourceEntity() { return source; } }
    static boolean apply(Level eventLevel, Player player, Explosion explosion) {
        %s
        level.writes++;
        return true;
    }
    public static void main(String[] args) {
        var event = new ServerLevel();
        var other = new ServerLevel();
        var tnt = new Explosion(new PrimedTnt(event));
        boolean wrongOwner = apply(event, new Player(other), tnt);
        boolean wrongSource = apply(event, new Player(event), new Explosion(new PrimedTnt(other)));
        boolean unrelated = apply(event, new Player(event), new Explosion(new Object()));
        boolean valid = apply(event, new Player(event), tnt);
        System.out.printf("otherWorldWrites=%%d eventWrites=%%d ownerMismatch=%%b sourceMismatch=%%b unrelated=%%b valid=%%b%%n",
            other.writes, event.writes, wrongOwner, wrongSource, unrelated, valid);
        if (other.writes != 0 || event.writes != 1 || wrongOwner || wrongSource || unrelated || !valid)
            System.exit(1);
    }
}
"""
failed = False
for loader, name in [('fabric', 'FabricBootstrap'), ('neoforge', 'NeoForgeBootstrap')]:
    source = next((ROOT / loader / 'src/main/java').rglob(name + '.java')).read_text()
    method = source.split('boolean processBlastExplosion(', 1)[1].split('var xp = BigDecimal.ZERO;', 1)[0]
    if 'var level = player.serverLevel();' in method:
        selection = 'var level = player.serverLevel();'
    else:
        selection = method[method.index('if (!(eventLevel instanceof'):].split('return false;', 1)[0] + 'return false;'
        selection = selection.replace('net.minecraft.server.level.', '').replace('net.minecraft.world.entity.item.', '')
        caller = (next((ROOT / loader / 'src/main/java').rglob('ExplosionMixin.java')).read_text()
                  if loader == 'fabric' else source)
        call = 'level' if loader == 'fabric' else 'event.getLevel()'
        assert 'processBlastExplosion(' + call + ', explosion)' in caller
    with tempfile.TemporaryDirectory() as work:
        file = Path(work) / 'WorldProbe.java'
        file.write_text(STUB % selection)
        print(loader, flush=True)
        result = subprocess.run(['java', '-Xmx96m', '-XX:ActiveProcessorCount=1', str(file)])
        failed |= result.returncode != 0
raise SystemExit(int(failed))
