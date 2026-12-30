package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.time.Instant;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.storage.LevelResource;

public final class FieldGameTest implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE, batch = "field")
    public void fieldJourney(GameTestHelper helper) {
        var level = helper.getLevel();
        var biome = level.getBiome(helper.absolutePos(net.minecraft.core.BlockPos.ZERO)).unwrapKey()
                .orElseThrow().location().toString();
        var db = level.getServer().getWorldPath(LevelResource.ROOT).resolve("journey-" + UUID.randomUUID() + ".sqlite");
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL).getUUID();
        var subject = UUID.randomUUID();
        var time = Instant.now();
        try (var ledger = new PokemonLedger(db)) {
            for (var skill : java.util.List.of(PokemonSkill.POKEANGLER, PokemonSkill.RESEARCHER, PokemonSkill.HUNTER)) {
                String prefix = switch (skill) {
                    case HUNTER -> "capture/";
                    case RESEARCHER -> "scan/" + player + "/";
                    default -> "fish/";
                };
                var action = new PokemonLedger.Action(prefix + subject, skill, player, subject, "pack:regional", biome, time);
                helper.assertTrue(ledger.submitReceipt(action, 0).join().xp() > 0, skill.id);
                helper.assertTrue(ledger.submitReceipt(action, 0).join().xp() == 0, "replay");
            }
        }
        try (var ledger = new PokemonLedger(db)) {
            var scores = ledger.view(player).join().xp();
            helper.assertTrue(scores.values().stream().mapToInt(Integer::intValue).sum() == 40, "incorrect journey XP");
            helper.assertTrue(ledger.journal(player, PokemonSkill.RESEARCHER, 1, time).join()
                    .entries().getFirst().contains(biome), "biome missing");
        }
        helper.succeed();
    }
}
