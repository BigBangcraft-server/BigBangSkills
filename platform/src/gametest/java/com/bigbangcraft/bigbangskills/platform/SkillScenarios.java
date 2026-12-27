package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.AbilityService;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;
import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public abstract class SkillScenarios {
    protected abstract Class<?> bootstrap();
    protected abstract void click(ServerPlayer player, BlockHitResult hit);
    protected abstract void use(ServerPlayer player);
    protected abstract void fish(ServerPlayer player, net.minecraft.world.entity.projectile.FishingHook hook);
    protected abstract void arrowOrigin(net.minecraft.world.entity.projectile.AbstractArrow arrow);
    protected abstract void brew(ServerPlayer player, BlockPos pos, NonNullList<ItemStack> items, boolean before);
    protected abstract void tame(ServerPlayer player, net.minecraft.world.entity.animal.Animal animal);

    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    // Real ServerPlayer identity and join event. No exemptions in ClassicGate, no external client.
    private record Session(SkillScenarios adapter, GameTestHelper h, ServerPlayer player, EmbeddedChannel channel, PlayerProgress progress) {
        BlockPos pos() { return h.absolutePos(new BlockPos(2, 2, 2)); }

        void command(String line) {
            player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), line);
        }

        List<ClientboundSystemChatPacket> messages() {
            channel.runPendingTasks();
            channel.flushOutbound();
            var messages = channel.outboundMessages().stream().filter(ClientboundSystemChatPacket.class::isInstance)
                    .map(ClientboundSystemChatPacket.class::cast).toList();
            channel.outboundMessages().clear();
            return messages;
        }

        String response(String command) {
            messages();
            command(command);
            return messages().stream().map(m -> m.content().getString()).collect(java.util.stream.Collectors.joining("\n"));
        }

        void expect(String command, String fragment) {
            var output = response(command);
            h.assertTrue(output.contains(fragment), command + " expected " + fragment + ", got " + output);
        }

        void slot(int index) { player.containerMenu.clicked(index, 0, ClickType.PICKUP, player); }

        String title(int index) { return player.containerMenu.getSlot(index).getItem().getHoverName().getString(); }

        void xp(String skill, String expected) {
            var amount = progress.get(SkillId.parseUserInput(skill)).totalXp();
            h.assertTrue(amount.compareTo(new BigDecimal(expected)) == 0, skill + " expected " + expected + ", got " + amount);
        }

        void click() {
            adapter.click(player,
                    new BlockHitResult(Vec3.atCenterOf(pos()), Direction.UP, pos(), false));
        }
    }

    private void run(GameTestHelper h, Consumer<Session> test) {
        run(h, session -> CompletableFuture.completedFuture(null), test);
    }

    private void run(GameTestHelper h, java.util.function.Function<Session, CompletableFuture<?>> prepare, Consumer<Session> test) {
        var level = h.getLevel();
        var server = level.getServer();
        var id = UUID.randomUUID();
        var profile = new GameProfile(id, "Lab" + id.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(h.absolutePos(new BlockPos(1, 2, 1))));
        player.setNoGravity(true);
        var service = field("progress", PlayerProgressService.class);
        var ready = new CompletableFuture<Session>();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(service.progress(id).isPresent(), "SQL profile not loaded"))
                .thenExecute(() -> {
                    var session = new Session(this, h, player, channel, service.progress(id).orElseThrow());
                    session.messages();
                    prepare.apply(session).whenComplete((ignored, failure) -> {
                        if (failure == null) ready.complete(session);
                        else ready.completeExceptionally(failure);
                    });
                })
                .thenWaitUntil(() -> h.assertTrue(ready.isDone(), "SQL setup did not complete"))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(ClassicGate.allows(player), "Survival session rejected");
                        test.accept(ready.join());
                    } finally {
                        server.getPlayerList().remove(player);
                        channel.finishAndReleaseAll();
                    }
                }).thenSucceed();
    }

    protected void scenario_rankings(GameTestHelper h) {
        var service = field("progress", PlayerProgressService.class);
        var scope = ProgressionScope.server("default");
        var swords = SkillId.parseUserInput("swords");
        run(h, s -> {
            var server = s.player().getServer();
            var writes = new ArrayList<CompletableFuture<PlayerProgressService.AdminResult>>();
            for (int i = 1; i <= 11; i++) {
                var id = UUID.randomUUID();
                if (server.getProfileCache() != null) server.getProfileCache().add(new GameProfile(id, "Offline" + i));
                writes.add(service.adminSet(id, swords, BigDecimal.valueOf(50000 + i), scope, "game_test").toCompletableFuture());
            }
            return CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new)).thenComposeAsync(n -> {
                h.assertTrue(writes.stream().allMatch(f -> f.join().accepted()), "Offline setup rejected");
                var change = service.adminSet(s.player().getUUID(), swords, new BigDecimal("5000000"), scope, "game_test");
                h.assertTrue(change.toCompletableFuture().getNow(null).accepted(), "Online setup rejected");
                s.messages();
                s.command("skills top");
                return service.rankings(scope, ClassicGate.access());
            }, server);
        }, s -> {
            var player = s.player();
            var name = player.getGameProfile().getName();
            boolean cache = player.getServer().getProfileCache() != null;
            var second = cache ? "Offline11" : "Jogador desconectado";
            var cold = s.messages();
            h.assertTrue(cold.stream().anyMatch(m -> m.content().getString().contains("Top · Poder geral")), "General top missing " + cold);
            h.assertTrue(cold.stream().anyMatch(m -> m.content().getString().startsWith("#1 " + name + " · Poder ")), "Wrong leader");
            for (var command : List.of("skills top espada", "bigbangskills top espadas", "mctop swords", "status top ESPADA",
                    "bbs top bigbangskills:swords", "skills stats top espada")) {
                var output = s.response(command);
                h.assertTrue(output.contains("Top · Espadas · 1/") && output.contains("#1 " + name)
                        && output.contains("#2 " + second) && output.contains("50011 XP") && output.contains("Sua posição · #1")
                        && output.contains("Próxima"), command + " unexpected " + output);
            }
            s.expect("mctop 2", "Poder geral · 2/");
            s.expect("skills top espada 2", "50002 XP");
            s.expect("skills top mineração", "Top · Mineração");
            s.expect("skills top fundição", "Mineração + Reparo");
            s.expect("skills top espada 0", "Use /skills top");
            s.expect("skills top espada 999999999999999", "Use /skills top");
            s.expect("skills top 9999", "Escolha uma página");
            s.expect("skills top inexistente", "não encontrada");
            s.expect("skills rank espada", "Espadas · #1");
            s.expect("mcrank", "Poder geral · #1");
            s.expect("mcstats", name + " · Poder ");
            s.expect("skills status", "Espadas ");
            s.expect("skills espada", "XP total");
            s.expect("skills recargas", "Recargas de habilidades");
            s.expect("skills ajuda", "/skills top");
            s.command("bigbangskills");
            h.assertTrue(s.title(2).contains("Poder geral"), "Missing general rank");
            s.slot(2);
            h.assertTrue(s.title(11).equals("1º " + name), "General ranking mismatch " + s.title(11));
            s.slot(42);
            h.assertTrue(s.title(4).contains("Página 2/") && s.title(44).equals("Minha posição"), "Next page");
            s.slot(38);
            h.assertTrue(s.title(4).contains("Página 1/"), "Previous page");
            s.slot(36);
            s.slot(19);
            s.slot(44);
            h.assertTrue(s.title(12).equals("2º " + second), "Swords ranking mismatch " + s.title(12));
            s.slot(42);
            s.slot(44);
            h.assertTrue(s.title(11).equals("1º " + name), "Own position");
            player.closeContainer();
            s.xp("swords", "5000000");
        });
    }

    private <T> T field(String name, Class<T> type) {
        try {
            var instance = bootstrap().getDeclaredField("INSTANCE");
            var property = bootstrap().getDeclaredField(name);
            instance.setAccessible(true);
            property.setAccessible(true);
            return type.cast(property.get(instance.get(null)));
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    protected void scenario_messages(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            p.setItemInHand(HAND, new ItemStack(Items.IRON_PICKAXE));
            h.getLevel().setBlockAndUpdate(s.pos(), Blocks.STONE.defaultBlockState());
            for (int i = 0; i < 100; i++) {
                s.click();
                use(p);
            }
            h.assertTrue(s.messages().isEmpty(), "Locked clicks flooded chat or action bar");
            s.command("skills ability mining super_breaker");
            var locked = s.messages();
            h.assertTrue(locked.size() == 1 && locked.getFirst().overlay()
                    && locked.getFirst().content().getString().contains("nível 5 em Mineração")
                    && locked.getFirst().content().getStyle().getColor() != null, "Missing colored PT-BR hint " + locked);
            var server = p.getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                    "skillsadmin level set " + p.getGameProfile().getName() + " mining 5");
            s.xp("mining", "57200");
            s.messages();
            p.setGameMode(GameType.CREATIVE);
            s.click();
            p.setGameMode(GameType.SURVIVAL);
            s.messages();
            h.getLevel().setBlockAndUpdate(s.pos(), Blocks.CHEST.defaultBlockState());
            s.click();
            h.assertTrue(s.messages().isEmpty(), "Opening a chest spent a cooldown");
            h.getLevel().setBlockAndUpdate(s.pos(), Blocks.STONE.defaultBlockState());
            for (int i = 0; i < 100; i++) s.click();
            var notices = s.messages();
            h.assertTrue(notices.size() == 1 && notices.getFirst().overlay()
                    && notices.getFirst().content().getString().contains("ativada por 3 s"), "Activation flood " + notices);
            s.command("skills ability mining super_breaker");
            var active = s.messages();
            h.assertTrue(active.size() == 1 && active.getFirst().overlay()
                    && active.getFirst().content().getString().contains("já está em uso"), "Active command hint");
            // Ending a session removes the temporary effect but must not reset its cooldown.
            field("abilities", AbilityService.class).clear(p.getUUID());
            for (int i = 0; i < 100; i++) s.click();
            h.assertTrue(s.messages().isEmpty(), "Held use produced repeated cooldown notices");
            s.command("skills ability mining super_breaker");
            var cooldown = s.messages();
            h.assertTrue(cooldown.size() == 1 && cooldown.getFirst().overlay()
                    && cooldown.getFirst().content().getString().matches(".*recarga.*[1-9][0-9]* s"), "Missing cooldown " + cooldown);
            s.command("skills ability woodcutting tree_feller");
            var paused = s.messages();
            h.assertTrue(paused.size() == 1 && paused.getFirst().content().getString().contains("desativada"), "Unavailable tree feller");
            s.command("skills texto");
            var overview = s.messages();
            h.assertTrue(overview.size() == 21 && overview.stream().allMatch(line -> !line.overlay()
                    && line.content().getStyle().getColor() != null), "Unstyled overview " + overview.size());
            s.command("skills");
            h.assertTrue(p.containerMenu != p.inventoryMenu, "Dashboard failed to open");
            p.closeContainer();
        });
    }

    protected void scenario_gathering(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var pos = s.pos();
            var world = h.getLevel();
            p.setItemInHand(HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            world.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            h.assertTrue(p.gameMode.destroyBlock(pos), "Stone break");
            s.xp("mining", "15");
            p.setItemInHand(HAND, new ItemStack(Items.IRON_AXE));
            world.setBlockAndUpdate(pos, Blocks.OAK_LOG.defaultBlockState());
            p.gameMode.destroyBlock(pos);
            s.xp("woodcutting", "70");
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SHOVEL));
            world.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
            p.gameMode.destroyBlock(pos);
            s.xp("excavation", "40");
            world.setBlockAndUpdate(pos.below(), Blocks.FARMLAND.defaultBlockState());
            p.setItemInHand(HAND, new ItemStack(Items.IRON_HOE));
            world.setBlockAndUpdate(pos, Blocks.WHEAT.defaultBlockState());
            p.gameMode.destroyBlock(pos);
            s.xp("herbalism", "0");
            world.setBlockAndUpdate(pos, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
            p.gameMode.destroyBlock(pos);
            s.xp("herbalism", "50");
        });
    }

    protected void scenario_placedOre(GameTestHelper h) {
        run(h, s -> {
            var pos = s.pos();
            var world = h.getLevel();
            var player = s.player();
            world.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            player.setItemInHand(HAND, new ItemStack(Items.DIAMOND_ORE));
            player.gameMode.useItemOn(player, world, player.getMainHandItem(), HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos.below()), Direction.UP, pos.below(), false));
            h.assertTrue(world.getBlockState(pos).is(Blocks.DIAMOND_ORE), "Ore not placed");
            player.setItemInHand(HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            h.assertTrue(player.gameMode.destroyBlock(pos), "Ore not broken");
            s.xp("mining", "0");
        });
    }

    protected void scenario_stations(GameTestHelper h) {
        run(h, s -> {
            var world = h.getLevel();
            var pos = s.pos();
            world.setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
            var furnace = (FurnaceBlockEntity) world.getBlockEntity(pos);
            furnace.setItem(2, new ItemStack(Items.IRON_INGOT));
            var slot = new FurnaceResultSlot(s.player(), furnace, 2, 0, 0);
            var output = slot.remove(1);
            slot.onTake(s.player(), output);
            slot.onTake(s.player(), output);
            s.xp("smelting", "0");
            s.xp("mining", "12.5");
            s.xp("repair", "12.5");
            world.setBlockAndUpdate(pos, Blocks.BREWING_STAND.defaultBlockState());
            var items = NonNullList.withSize(5, ItemStack.EMPTY);
            items.set(0, PotionContents.createItemStack(Items.POTION, Potions.WATER));
            brew(s.player(), pos, items, true);
            items.set(0, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD));
            brew(s.player(), pos, items, false);
            brew(s.player(), pos, items, false);
            s.xp("alchemy", "666");
        });
    }

    protected void scenario_taming(GameTestHelper h) {
        run(h, s -> {
            var wolf = h.spawn(EntityType.WOLF, 2, 2, 2);
            tame(s.player(), wolf);
            s.xp("taming", "250");
            tame(s.player(), wolf);
            var summon = h.spawn(EntityType.WOLF, 2, 2, 2);
            summon.addTag("bigbangskills_cotw");
            tame(s.player(), summon);
            s.xp("taming", "250");
            var horse = h.spawn(EntityType.HORSE, 2, 2, 2);
            tame(s.player(), horse);
            tame(s.player(), horse);
            s.xp("taming", "1250");
        });
    }

    protected void scenario_salvageSwap(GameTestHelper h) {
        run(h, s -> {
            h.getLevel().setBlockAndUpdate(s.pos(), Blocks.GOLD_BLOCK.defaultBlockState());
            s.player().setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            s.click();
            s.player().getInventory().selected = 1;
            var identical = new ItemStack(Items.IRON_SWORD);
            s.player().setItemInHand(HAND, identical);
            s.click();
            h.assertTrue(!identical.isEmpty(), "Confirmation carried over to another slot");
            var other = new ItemStack(Items.IRON_SWORD);
            other.set(DataComponents.CUSTOM_NAME, Component.literal("Segunda espada"));
            s.player().setItemInHand(HAND, other);
            s.click();
            h.assertTrue(!other.isEmpty(), "Different item consumed without confirmation");
            s.click();
            h.assertTrue(other.isEmpty(), "Confirmed item still present");
            s.xp("salvage", "0");
        });
    }

    protected void scenario_melee(GameTestHelper h) {
        run(h, s -> {
            var player = s.player();
            for (var skill : List.of("swords", "axes", "maces", "tridents", "spears", "unarmed")) {
                player.setItemInHand(HAND, new ItemStack(switch (skill) {
                    case "swords" -> Items.IRON_SWORD;
                    case "axes" -> Items.IRON_AXE;
                    case "maces" -> Items.MACE;
                    case "tridents" -> Items.TRIDENT;
                    case "spears" -> Items.STICK; // Configured only in the isolated GameTest server.
                    default -> Items.AIR;
                }));
                var mob = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                mob.setNoAi(true);
                player.attack(mob);
                var xp = s.progress().get(SkillId.parseUserInput(skill)).totalXp();
                h.assertTrue(xp.signum() > 0, skill + " missed direct hit, health=" + mob.getHealth());
                var synthetic = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                synthetic.hurt(player.damageSources().playerAttack(player), 5);
                s.xp(skill, xp.toPlainString());
            }
        });
    }

    protected void scenario_fishingAndFalls(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            p.setItemInHand(HAND, new ItemStack(Items.FISHING_ROD));
            var hook = new net.minecraft.world.entity.projectile.FishingHook(p, h.getLevel(), 0, 0);
            fish(p, hook);
            s.xp("fishing", "100");
            fish(p, hook);
            s.xp("fishing", "100");
            // Leave the vanilla spawn immunity interval before testing fall damage.
            for (int i = 0; i < 65; i++) p.tick();
            p.fallDistance = 8;
            boolean hurt = p.causeFallDamage(8, 1, p.damageSources().fall());
            h.assertTrue(s.progress().get(SkillId.parseUserInput("acrobatics")).totalXp().signum() > 0, "Fall not recorded, hurt=" + hurt + " HP=" + p.getHealth());
        });
    }

    protected void scenario_teleport(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            for (int i = 0; i < 65; i++) p.tick();
            boolean moved = p.teleportTo(h.getLevel(), p.getX() + 1, p.getY(), p.getZ(), Set.of(), 0, 0);
            h.assertTrue(moved, "Teleport failed");
            p.fallDistance = 8;
            h.assertTrue(p.causeFallDamage(8, 1, p.damageSources().fall()), "Fall did not cause damage");
            s.xp("acrobatics", "0");
        });
    }

    protected void scenario_projectiles(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            for (var item : List.of(Items.BOW, Items.CROSSBOW)) {
                var mob = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                var arrow = new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), p,
                        new ItemStack(Items.ARROW), new ItemStack(item));
                arrow.setDeltaMovement(0, 0, 3);
                arrowOrigin(arrow);
                mob.hurt(p.damageSources().arrow(arrow, p), 5);
                String skill = item == Items.BOW ? "archery" : "crossbows";
                h.assertTrue(s.progress().get(SkillId.parseUserInput(skill)).totalXp().signum() > 0, skill + " missed");
                s.xp("swords", "0");
            }
        });
    }

    protected void scenario_repair(GameTestHelper h) {
        run(h, s -> {
            h.getLevel().setBlockAndUpdate(s.pos(), Blocks.IRON_BLOCK.defaultBlockState());
            var sword = new ItemStack(Items.IRON_SWORD);
            sword.setDamageValue(100);
            var ingots = new ItemStack(Items.IRON_INGOT, 2);
            s.player().setItemInHand(HAND, sword);
            s.player().getInventory().setItem(1, ingots);
            s.click();
            s.xp("repair", "0");
            h.assertTrue(sword.getDamageValue() == 100 && ingots.getCount() == 2, "Unconfirmed repair");
            s.click();
            h.assertTrue(sword.getDamageValue() < 100 && ingots.getCount() == 1, "Missing repair");
            h.assertTrue(s.progress().get(SkillId.parseUserInput("repair")).totalXp().signum() > 0, "No repair credit");
        });
    }
}
