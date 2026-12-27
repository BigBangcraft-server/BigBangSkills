package com.bigbangcraft.bigbangskills.fabric;

import com.bigbangcraft.bigbangskills.common.progression.PracticeProgress;
import com.bigbangcraft.bigbangskills.platform.ClassicGate;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.time.LocalDate;
import java.time.ZoneId;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Local, server-only practice. No gameplay XP, SQL writes, extra drops or levels. */
final class CraftPractice {
    static final boolean ENABLED = Boolean.getBoolean("bigbangskills.headPractice.enabled");
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    static final Codec<PracticeProgress> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("hundredths").forGetter(PracticeProgress::hundredths),
            Codec.LONG.fieldOf("day").forGetter(PracticeProgress::day),
            Codec.STRING.listOf().fieldOf("items").forGetter(PracticeProgress::items)
    ).apply(instance, PracticeProgress::new));

    enum Craft {
        SALVAGE("salvage", "Salvamento"), SMELTING("smelting", "Fundição");
        final String id;
        final String label;
        final AttachmentType<PracticeProgress> data;

        Craft(String id, String label) {
            this.id = id;
            this.label = label;
            data = AttachmentRegistry.create(ResourceLocation.fromNamespaceAndPath("bigbangskills", "practice_" + id),
                    builder -> builder.persistent(CODEC).copyOnDeath());
        }
    }

    // Register readers even when disabled so a temporary opt-out preserves existing player saves.
    static void register() { Craft.values(); }

    static void earn(ServerPlayer player, Craft craft, String item) {
        if (!ENABLED) return;
        try {
            var server = player.getServer();
            if (server == null || !server.isSameThread() || server.getPlayerList().getPlayer(player.getUUID()) != player
                    || !player.isAlive() || player.isCreative() || player.isSpectator() || player instanceof FakePlayer
                    || server.getPlayerList().isOp(player.getGameProfile()) || !ClassicGate.allows(player)) return;
            var before = player.getAttachedOrElse(craft.data, PracticeProgress.EMPTY);
            long today = LocalDate.now(ZONE).toEpochDay();
            if (today == before.day() && before.items().contains(item)) return;
            var after = before.earn(today, item, HeadRate.practicePercent(player, craft.id));
            if (before == after) return;
            player.setAttached(craft.data, after);
            long extra = after.hundredths() - before.hundredths() - 100;
            FabricBootstrap.LOGGER.info("Prática skill={} item={} base=100 extra={} unidade=centésimos", craft.id, item, extra);
            player.displayClientMessage(Component.literal("Prática de " + craft.label + "  +1,00"
                    + (extra > 0 ? "  (chapéu +" + java.math.BigDecimal.valueOf(extra, 2).toPlainString().replace('.', ',') + ")" : "")
                    + "  •  Total " + after.display()).withStyle(net.minecraft.ChatFormatting.GREEN), true);
        } catch (RuntimeException | LinkageError failure) {
            FabricBootstrap.LOGGER.warn("Falha na prática de {}", craft.id, failure);
        }
    }

    static int show(ServerPlayer player) {
        if (!ENABLED || !ClassicGate.allows(player)) return 0;
        for (Craft craft : Craft.values()) {
            var value = player.getAttachedOrElse(craft.data, PracticeProgress.EMPTY);
            player.sendSystemMessage(Component.literal("Prática de " + craft.label + "  •  " + value.display() + " XP de prática").withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        return 1;
    }
}
