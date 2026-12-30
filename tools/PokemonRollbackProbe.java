package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Compiled against each server JAR separately by pokemon-rollback.sh. No game classes needed. */
public final class PokemonRollbackProbe {
    public static void main(String[] args) {
        var phase = args[0];
        var owner = new UUID(77, 1);
        var subject = new UUID(77, 2);
        var now = Instant.parse("2026-12-28T14:45:00Z");
        boolean first = phase.equals("before");
        try (var ledger = new PokemonLedger(Path.of("rollback.sqlite"))) {
            var scan = new PokemonLedger.Action("scan/" + subject, PokemonSkill.RESEARCHER, owner, subject,
                    "cobblemon:bidoof", "minecraft:plains", now);
            var result = ledger.submit(scan).join();
            assert result == (first ? PokemonLedger.Result.APPLIED : PokemonLedger.Result.REPLAY) : result;
            var route = ledger.reserveEffect(PokemonLedger.Effect.ROUTE, owner, phase, now, Duration.ofMinutes(2)).join();
            assert route == (first ? PokemonLedger.Use.RESERVED : PokemonLedger.Use.COOLDOWN) : route;
            if (phase.equals("candidate") || phase.equals("return")) {
                var fish = PokemonSkill.valueOf("POKEANGLER");
                var target = new UUID(77, 3);
                var catchFish = new PokemonLedger.Action("fish/" + target, fish, owner, target,
                        "cobblemon:magikarp", "minecraft:river", now);
                var receipt = ledger.submit(catchFish).join();
                assert receipt == (phase.equals("candidate") ? PokemonLedger.Result.APPLIED : PokemonLedger.Result.REPLAY) : receipt;
                assert ledger.view(owner).join().xp().get(fish) == 10;
            }
            var xp = ledger.view(owner).join().xp();
            assert xp.get(PokemonSkill.RESEARCHER) == 18 : xp;
            System.out.println(phase + " " + result + " " + route + " " + xp);
        }
    }
}
