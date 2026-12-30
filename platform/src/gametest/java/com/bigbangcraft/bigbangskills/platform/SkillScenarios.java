package com.bigbangcraft.bigbangskills.platform;

import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.enchantment.Enchantments;
import java.time.Instant;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.AbilityService;
import com.bigbangcraft.bigbangskills.common.antiexploit.BlockKey;
import com.bigbangcraft.bigbangskills.common.antiexploit.BlockProvenanceService;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;
import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public abstract class SkillScenarios {
    protected abstract Class<?> bootstrap();
    protected abstract void click(ServerPlayer player, BlockHitResult hit);
    protected abstract void use(ServerPlayer player, InteractionHand hand);
    protected void use(ServerPlayer player) { use(player, HAND); }
    protected abstract void fish(ServerPlayer player, net.minecraft.world.entity.projectile.FishingHook hook);
    protected abstract void leftClick(ServerPlayer player, BlockPos pos);
    protected abstract void inspectPet(ServerPlayer player, net.minecraft.world.entity.Entity pet);
    protected abstract void ice(net.minecraft.world.entity.projectile.FishingHook hook);
    protected abstract boolean bounce(Arrow arrow, BlockHitResult hit);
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

        private List<ClientboundSystemChatPacket> peekMessages() {
            channel.runPendingTasks();
            channel.flushOutbound();
            return channel.outboundMessages().stream().filter(ClientboundSystemChatPacket.class::isInstance)
                    .map(ClientboundSystemChatPacket.class::cast).toList();
        }

        List<ClientboundSystemChatPacket> messages() {
            var messages = peekMessages();
            channel.outboundMessages().clear();
            return messages;
        }

        // The SQL future may finish one tick before the server sends the reply.
        void waitForMessage(String fragment, CompletableFuture<Void> delivered) {
            if (peekMessages().stream().anyMatch(m -> m.content().getString().contains(fragment))) delivered.complete(null);
            else h.runAfterDelay(1, () -> waitForMessage(fragment, delivered));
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
        var sequence = h.startSequence();
        visit(h, sequence, UUID.randomUUID(), prepare, test);
        sequence.thenSucceed();
    }

    private void visit(GameTestHelper h, GameTestSequence sequence, UUID id,
                       java.util.function.Function<Session, CompletableFuture<?>> prepare, Consumer<Session> test) {
        var level = h.getLevel();
        var server = level.getServer();
        var profile = new GameProfile(id, "Lab" + id.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var service = field("progress", PlayerProgressService.class);
        var ready = new CompletableFuture<Session>();
        sequence.thenExecute(() -> {
                    // Constructing the next player earlier would rebind the first visit's advancements.
                    var player = new ServerPlayer(server, level, profile, cookie.clientInformation());
                    server.getPlayerList().placeNewPlayer(connection, player, cookie);
                    player.setGameMode(GameType.SURVIVAL);
                    player.setPos(Vec3.atCenterOf(h.absolutePos(new BlockPos(1, 2, 1))));
                    player.setNoGravity(true);
                })
                .thenWaitUntil(() -> h.assertTrue(service.progress(id).isPresent(), "SQL profile not loaded"))
                .thenExecute(() -> {
                    var player = server.getPlayerList().getPlayer(id);
                    var session = new Session(this, h, player, channel, service.progress(id).orElseThrow());
                    session.messages();
                    prepare.apply(session).whenComplete((ignored, failure) -> {
                        if (failure == null) ready.complete(session);
                        else ready.completeExceptionally(failure);
                    });
                })
                .thenWaitUntil(() -> h.assertTrue(ready.isDone(), "SQL setup did not complete"))
                .thenExecute(() -> {
                    var player = server.getPlayerList().getPlayer(id);
                    try {
                        h.assertTrue(ClassicGate.allows(player), "Survival session rejected");
                        test.accept(ready.join());
                    } finally {
                        player.connection.onDisconnect(new DisconnectionDetails(Component.literal("GameTest")));
                        channel.finishAndReleaseAll();
                    }
                });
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
                var delivered = new CompletableFuture<Void>();
                s.waitForMessage("Top · Poder geral", delivered);
                return delivered;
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
            String help = s.response("skills mining");
            h.assertTrue(help.contains("Mineração Explosiva · O comando ativa") && help.contains("TNT")
                            && help.contains("Super Quebra · Clique direito") && help.contains("em até 4 s"),
                    "Mining help mixed up immediate activation and preparation");
            s.command("skills ability mining super_breaker");
            var locked = s.messages();
            h.assertTrue(locked.size() == 1 && locked.getFirst().overlay()
                    && locked.getFirst().content().getString().contains("nível 50 em Mineração")
                    && locked.getFirst().content().getStyle().getColor() != null, "Missing colored PT-BR hint " + locked);
            var server = p.getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                    "skillsadmin level set " + p.getGameProfile().getName() + " mining 50");
            s.xp("mining", "75500");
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
            var ready = s.messages();
            h.assertTrue(ready.size() == 1 && ready.getFirst().content().getString().contains("em preparo"), "Preparation " + ready);
            h.assertTrue(field("abilities", AbilityService.class).secondsLeft(p.getUUID(), "mining.super_breaker") == 0, "Spent before break");
            h.assertTrue(p.gameMode.destroyBlock(s.pos()), "First mining action");
            var notices = s.messages();
            h.assertTrue(notices.size() == 1 && notices.getFirst().overlay()
                    && notices.getFirst().content().getString().contains("ativada por 3 s"), "Activation flood " + notices);
            s.command("skills ability mining super_breaker");
            var active = s.messages();
            h.assertTrue(active.size() == 1 && active.getFirst().overlay()
                    && active.getFirst().content().getString().contains("já está em uso"), "Active command hint");
            h.getLevel().setBlockAndUpdate(s.pos(), Blocks.STONE.defaultBlockState());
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

    protected void scenario_ultimine(GameTestHelper h) {
        try { Class.forName("dev.ftb.mods.ftbultimine.FTBUltimine"); }
        catch (ClassNotFoundException absent) { h.succeed(); return; }
        run(h, s -> {
            try {
                var player = s.player();
                var world = h.getLevel();
                player.setItemInHand(HAND, new ItemStack(Items.NETHERITE_PICKAXE));
                var dataClass = Class.forName("dev.ftb.mods.ftbultimine.FTBUltiminePlayerData");
                var data = dataClass.getConstructor(UUID.class).newInstance(player.getUUID());
                var cached = dataClass.getDeclaredField("cachedBlocks");
                cached.setAccessible(true);
                var method = Arrays.stream(Class.forName("dev.ftb.mods.ftbultimine.FTBUltimine").getDeclaredMethods())
                        .filter(m -> m.getName().equals("breakBlocksInShape")).findFirst().orElseThrow();
                method.setAccessible(true);
                var controller = Class.forName("com.bigbangcraft.bigbangskills.fabric.UltimineXp");
                var configure = controller.getMethod("configure", java.nio.file.Path.class);
                var config = java.nio.file.Path.of("config", "bigbangskills", "ultimine.properties");
                for (boolean extra : new boolean[] {false, true}) {
                    java.nio.file.Files.writeString(config, "extra_block_xp=" + extra + "\n");
                    configure.invoke(null, config);
                    var blocks = new ArrayList<BlockPos>();
                    var start = s.pos().offset(extra ? 12 : 0, 0, 0);
                    for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) {
                        var pos = start.offset(x, 0, z);
                        world.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                        blocks.add(pos);
                    }
                    cached.set(data, blocks);
                    var before = s.progress().get(SkillId.parseUserInput("mining")).totalXp();
                    method.invoke(null, world, start, Blocks.STONE.defaultBlockState(), player,
                            new BlockHitResult(Vec3.atCenterOf(start), Direction.UP, start, false), data);
                    long broken = blocks.stream().filter(world::isEmptyBlock).count();
                    var gained = s.progress().get(SkillId.parseUserInput("mining")).totalXp().subtract(before);
                    h.assertTrue(broken == 64, "Ultimine broke " + broken + " blocks");
                    h.assertTrue(extra ? gained.compareTo(new BigDecimal("15")) > 0 : gained.compareTo(new BigDecimal("15")) == 0,
                            "Ultimine extra=" + extra + " gained=" + gained);
                }
                java.nio.file.Files.writeString(config, "extra_block_xp=false\n");
                configure.invoke(null, config);
                var single = s.pos().offset(24, 0, 0);
                world.setBlockAndUpdate(single, Blocks.STONE.defaultBlockState());
                var before = s.progress().get(SkillId.parseUserInput("mining")).totalXp();
                h.assertTrue(player.gameMode.destroyBlock(single), "ordinary break failed");
                h.assertTrue(s.progress().get(SkillId.parseUserInput("mining")).totalXp().compareTo(before) > 0,
                        "ordinary break lost XP");
            } catch (ReflectiveOperationException | java.io.IOException failure) { throw new AssertionError(failure); }
        });
    }

    protected void scenario_reloadGameplay(GameTestHelper h) {
        run(h, s -> {
            var root = Path.of("config", "bigbangskills");
            var rules = root.resolve("skills.properties");
            var miningTable = root.resolve("skills/mining-xp.properties");
            var actions = root.resolve("skills/actions-xp.properties");
            var formulas = root.resolve("skills/formulas.properties");
            var player = s.player();
            var server = player.getServer();
            Runnable reload = () -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "skillsadmin reload");
            // The scenario restores all files and live rules within the same server tick.
            try {
                var originalRules = Files.readString(rules);
                var originalMining = Files.readString(miningTable);
                var originalActions = Files.readString(actions);
                var originalFormulas = Files.readString(formulas);
                try {
                    setLevel(s, "mining", 50);
                    setLevel(s, "excavation", 50);
                    player.setItemInHand(HAND, new ItemStack(Items.DIAMOND_PICKAXE));
                    auditBreak(s, Blocks.STONE);
                    s.xp("mining", "75515");

                    var abilities = field("abilities", AbilityService.class);
                    var excavation = SkillId.parseUserInput("excavation");
                    var drill = com.bigbangcraft.bigbangskills.common.ability.DefaultAbilityCatalog.all().get(excavation)
                            .stream().filter(a -> a.id().equals("excavation.giga_drill_breaker")).findFirst().orElseThrow();
                    h.assertTrue(abilities.activate(player.getUUID(), drill, 50, Instant.now(),
                            drill.cooldown(), java.time.Duration.ofSeconds(30)), "Cannot prepare cooldown fixture");
                    long cooldown = abilities.secondsLeft(player.getUUID(), drill.id());
                    Files.writeString(rules, originalRules + "\nskill.mining.xp_multiplier=0.5\n"
                            + "skill.mining.abilities_enabled=false\nskill.acrobatics.xp_multiplier=0.025\n");
                    Files.writeString(miningTable, originalMining + "\nminecraft:stone=40\n");
                    Files.writeString(actions, originalActions + "\nacrobatics|fall=640\n");
                    Files.writeString(formulas, originalFormulas + "\nexcavation.giga_drill_xp_multiplier=5\n");
                    reload.run();
                    h.assertTrue(abilities.secondsLeft(player.getUUID(), drill.id()) >= cooldown - 1
                            && abilities.isActive(player.getUUID(), drill.id(), Instant.now()), "Reload reset the active ability or cooldown");
                    s.expect("skills ability mining super_breaker", "desativada");
                    auditBreak(s, Blocks.STONE);
                    s.xp("mining", "75535");
                    player.setItemInHand(HAND, new ItemStack(Items.IRON_SHOVEL));
                    // Same 40 base XP as dirt, without a random 80 XP treasure at level 50.
                    // The separate Giga Drill scenario checks eligible treasure rolls.
                    auditBreak(s, Blocks.COARSE_DIRT);
                    s.xp("excavation", "75700");
                    // End the spawn protection period before simulating the landing.
                    for (int i = 0; i < 65; i++) player.tick();
                    land(s, 5, 18);
                    s.xp("acrobatics", "32");

                    player.setItemInHand(HAND, new ItemStack(Items.DIAMOND_PICKAXE));
                    Files.writeString(miningTable, originalMining + "\nminecraft:stone=1000\n");
                    Files.writeString(formulas, originalFormulas + "\nunknown.invalid=1\n");
                    reload.run();
                    auditBreak(s, Blocks.STONE);
                    s.xp("mining", "75555");

                    Files.writeString(formulas, originalFormulas);
                    Files.writeString(rules, originalRules + "\nexperience.linear_base=1021\n");
                    reload.run();
                    auditBreak(s, Blocks.STONE);
                    s.xp("mining", "75575");
                } finally {
                    Files.writeString(rules, originalRules);
                    Files.writeString(miningTable, originalMining);
                    Files.writeString(actions, originalActions);
                    Files.writeString(formulas, originalFormulas);
                    reload.run();
                }
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
    }

    private static void auditBreak(Session s, net.minecraft.world.level.block.Block block) {
        s.h().getLevel().setBlockAndUpdate(s.pos(), block.defaultBlockState());
        s.h().assertTrue(s.player().gameMode.destroyBlock(s.pos()), "Block break failed: " + block);
    }

    protected void scenario_gatheringTools(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var pos = s.pos();
            var world = h.getLevel();
            for (var item : List.of(Items.AIR, Items.IRON_SWORD, Items.IRON_SHOVEL, Items.IRON_AXE)) {
                p.setItemInHand(HAND, new ItemStack(item));
                world.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
                h.assertTrue(p.gameMode.destroyBlock(pos), "Diamond ore not broken");
                s.xp("mining", "0");
            }
            for (var item : List.of(Items.AIR, Items.IRON_SWORD, Items.IRON_SHOVEL, Items.DIAMOND_PICKAXE, Items.IRON_HOE)) {
                p.setItemInHand(HAND, new ItemStack(item));
                world.setBlockAndUpdate(pos, Blocks.OAK_LOG.defaultBlockState());
                h.assertTrue(p.gameMode.destroyBlock(pos), "Oak log not broken");
                s.xp("woodcutting", "0");
            }
            p.setItemInHand(HAND, new ItemStack(Items.IRON_HOE));
            world.setBlockAndUpdate(pos, Blocks.GLOWSTONE.defaultBlockState());
            h.assertTrue(p.gameMode.destroyBlock(pos), "Glowstone not broken with hoe");
            s.xp("mining", "15");
            p.setItemInHand(HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            world.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
            h.assertTrue(p.gameMode.destroyBlock(pos), "Diamond ore not broken with pickaxe");
            s.xp("mining", "2415");
            p.setItemInHand(HAND, new ItemStack(Items.IRON_AXE));
            world.setBlockAndUpdate(pos, Blocks.OAK_LOG.defaultBlockState());
            h.assertTrue(p.gameMode.destroyBlock(pos), "Oak log not broken with axe");
            s.xp("woodcutting", "70");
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
            for (var item : List.of(Items.AIR, Items.DIAMOND_PICKAXE, Items.IRON_AXE, Items.IRON_HOE)) {
                p.setItemInHand(HAND, new ItemStack(item));
                for (var block : List.of(Blocks.DIRT, Blocks.SAND, Blocks.GRAVEL)) {
                    world.setBlockAndUpdate(pos, block.defaultBlockState());
                    h.assertTrue(p.gameMode.destroyBlock(pos), block + " not broken with " + item);
                    s.xp("excavation", "0");
                    s.xp("mining", "15");
                    s.xp("woodcutting", "70");
                    s.xp("herbalism", "0");
                }
            }
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SHOVEL));
            world.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
            h.assertTrue(p.gameMode.destroyBlock(pos), "Natural dirt not broken");
            s.xp("excavation", "40");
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
            // A confirmed removal must release the old placement even if it paid no XP.
            world.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
            h.assertTrue(player.gameMode.destroyBlock(pos), "Natural control ore not broken");
            s.xp("mining", "2400");
        });
    }

    protected void scenario_blockIndex(GameTestHelper h) {
        new BlockIndexScenario(h, field("progress", PlayerProgressService.class)).start();
    }

    protected void scenario_blockRestart(GameTestHelper h) {
        var file = java.nio.file.Path.of("gametest-data", UUID.randomUUID() + ".dat");
        var world = UUID.randomUUID();
        var removed = new BlockKey(world, -1, -17, -33);
        var kept = new BlockKey(world, -2, -17, -33);
        var first = new BlockProvenanceService(2, file);
        var next = new BlockProvenanceService(2, file);
        var loaded = first.loadAsync().toCompletableFuture();
        var reloaded = new CompletableFuture<Void>();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(loaded.isDone(), "Initial load pending"))
                .thenExecute(() -> {
                    loaded.join();
                    first.markPlaced(removed);
                    first.markPlaced(kept);
                    first.clear(removed);
                    h.assertTrue(first.size() == 1 && first.reliable(), "Inconsistent live index");
                    first.shutdown(java.time.Duration.ofSeconds(5))
                            .thenComposeAsync(ignored -> next.loadAsync(), h.getLevel().getServer())
                            .whenComplete((ignored, failure) -> {
                                if (failure == null) reloaded.complete(null);
                                else reloaded.completeExceptionally(failure);
                            });
                })
                .thenWaitUntil(() -> h.assertTrue(reloaded.isDone(), "Index reload pending"))
                .thenExecute(() -> {
                    try (next) {
                        reloaded.join();
                        h.assertTrue(next.reliable() && next.size() == 1 && next.wasPlaced(kept)
                                && !next.wasPlaced(removed), "Reloaded marks differ");
                    }
                }).thenSucceed();
    }

    protected void scenario_blockTransfers(GameTestHelper h, boolean clearsAfterExplosion) {
        run(h, s -> {
            var world = h.getLevel();
            var index = field("provenance", BlockProvenanceService.class);
            var id = UUID.nameUUIDFromBytes(world.dimension().location().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            java.util.function.Function<BlockPos, BlockKey> key = pos -> new BlockKey(id, pos.getX(), pos.getY(), pos.getZ());
            h.assertTrue(index.reliable(), "Untrusted index");
            var source = s.pos();
            var target = source.east();
            world.setBlockAndUpdate(source, Blocks.WATER.defaultBlockState());
            index.markPlaced(key.apply(source));
            world.setBlockAndUpdate(target, Blocks.WATER.defaultBlockState());
            h.assertTrue(index.wasPlaced(key.apply(target)), "Fluid mark did not propagate");
            world.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(source, Blocks.AIR.defaultBlockState());
            h.assertTrue(!index.wasPlaced(key.apply(source)) && !index.wasPlaced(key.apply(target)), "Stale fluid mark");

            var piston = source.west();
            var state = Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
            world.setBlockAndUpdate(piston, state);
            world.setBlockAndUpdate(source, Blocks.DIAMOND_ORE.defaultBlockState());
            index.markPlaced(key.apply(source));
            world.setBlockAndUpdate(piston.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            h.assertTrue(state.triggerEvent(world, piston, 0, Direction.EAST.get3DDataValue()), "Piston did not extend");
            h.assertTrue(!index.wasPlaced(key.apply(source)) && index.wasPlaced(key.apply(target)), "Piston lost placement");

            // Fabric observes the final removal. NeoForge Detonate only knows candidate blocks.
            var blast = source.south();
            world.setBlockAndUpdate(blast, Blocks.DIRT.defaultBlockState());
            index.markPlaced(key.apply(blast));
            var center = Vec3.atCenterOf(blast);
            world.explode(null, center.x, center.y, center.z, 1.0F, Level.ExplosionInteraction.BLOCK);
            h.assertTrue(world.getBlockState(blast).isAir(), "Blast did not remove dirt");
            h.assertTrue(index.wasPlaced(key.apply(blast)) != clearsAfterExplosion, "Unexpected explosion cleanup");
            s.xp("mining", "0");
            s.xp("excavation", "0");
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
            s.click();
            h.assertTrue(!s.player().getMainHandItem().isEmpty(), "Salvage before first rank");
            var server = s.player().getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                    "skillsadmin level set " + s.player().getGameProfile().getName() + " repair 2");
            h.assertTrue(s.progress().get(SkillId.parseUserInput("salvage")).level() == 1, "Derived rank not refreshed");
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
                    case "spears" -> net.minecraft.core.registries.BuiltInRegistries.ITEM.get(LabSpears.MAPPED);
                    default -> Items.AIR;
                }));
                var mob = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                mob.setNoAi(true);
                float before = mob.getHealth();
                player.attack(mob);
                float lost = before - mob.getHealth();
                h.assertTrue(lost > 0 && mob.isAlive(), skill + " expected a nonlethal direct hit");
                // Natural zombies pay 2 XP per HP lost, after armour and before truncation.
                var expected = BigDecimal.valueOf(lost * 2.0).multiply(field("skillConfig", SkillConfig.class).directPveXpMultiplier()).setScale(4, java.math.RoundingMode.DOWN);
                s.xp(skill, expected.toPlainString());
                var synthetic = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                synthetic.hurt(player.damageSources().playerAttack(player), 5);
                s.xp(skill, expected.toPlainString());
            }
        });
    }

    protected void scenario_spears(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var preparation = field("preparation", AbilityActivation.class);
            var abilities = field("abilities", AbilityService.class);
            var factor = field("skillConfig", SkillConfig.class).directPveXpMultiplier();
            setLevel(s, "swords", 50);
            var total = BigDecimal.ZERO;
            for (var id : List.of(LabSpears.MAPPED, LabSpears.AUTOMATIC)) {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
                h.assertTrue(item instanceof SwordItem, "Missing registered weapon " + id);
                p.setItemInHand(HAND, new ItemStack(item));
                use(p);
                h.assertTrue(!preparation.interested(p, abilities), "Spear prepared a sword ability " + id);
                s.command("skills ability swords serrated_strikes");
                h.assertTrue(!preparation.interested(p, abilities), "Command prepared a sword with " + id);
                var mob = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                mob.setNoAi(true);
                float before = mob.getHealth();
                p.attack(mob);
                float lost = before - mob.getHealth();
                h.assertTrue(lost > 0 && mob.isAlive(), "No melee hit for " + id);
                total = total.add(BigDecimal.valueOf(lost * 2.0).multiply(factor).setScale(4, java.math.RoundingMode.DOWN));
                s.xp("spears", total.toPlainString());
                s.xp("swords", "75500");
                h.assertTrue(abilities.secondsLeft(p.getUUID(), "swords.serrated_strikes") == 0,
                        "Spear started sword cooldown");
            }
            if (java.nio.file.Files.exists(java.nio.file.Path.of("drop-limits"))) {
                // Use full-strength attacks against two equally unarmoured living targets.
                float base = spearHit(h, s, 0);
                h.assertTrue(!p.hasEffect(MobEffects.MOVEMENT_SPEED), "Momentum below rank one");
                float trained = spearHit(h, s, 1000);
                h.assertTrue(Math.abs(trained - base - 3.2f) < .001, "Spear mastery " + base + "/" + trained);
                var speed = p.getEffect(MobEffects.MOVEMENT_SPEED);
                h.assertTrue(speed != null && speed.getAmplifier() == 2 && speed.getDuration() == 400,
                        "Missing top-rank momentum");
                s.xp("swords", "75500");
            }
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            use(p);
            h.assertTrue(preparation.interested(p, abilities), "Vanilla sword no longer prepares");
        });
    }

    private float spearHit(GameTestHelper h, Session s, int level) {
        var p = s.player();
        setLevel(s, "spears", level);
        for (int i = 0; i < 24; i++) p.doTick();
        h.assertTrue(p.getAttackStrengthScale(.5f) == 1, "Attack not ready");
        var mob = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
        mob.setNoAi(true);
        for (var slot : EquipmentSlot.values()) if (slot.isArmor()) mob.setItemSlot(slot, ItemStack.EMPTY);
        mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        float before = mob.getHealth();
        p.attack(mob);
        h.assertTrue(mob.getHealth() < before && mob.isAlive(), "Missing spear damage");
        return before - mob.getHealth();
    }

    private void setLevel(Session s, String skill, int level) {
        var server = s.player().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                "skillsadmin level set " + s.player().getGameProfile().getName() + " " + skill + " " + level);
        s.h().assertTrue(s.progress().get(SkillId.parseUserInput(skill)).level() == level, "Cannot set " + skill + " to " + level);
    }

    protected void scenario_readyStrike(GameTestHelper h) {
        var abilities = field("abilities", AbilityService.class);
        var action = "swords.serrated_strikes";
        run(h, s -> {
            var p = s.player();
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(300);
            var swords = SkillId.parseUserInput("swords");
            var credit = field("skillConfig", SkillConfig.class).directPveXpMultiplier().multiply(BigDecimal.valueOf(40));
            for (int level : new int[]{49, 50, 51, 150, 200}) {
                setLevel(s, "swords", level);
                var before = s.progress().get(swords).totalXp();
                var zombie = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                p.attack(zombie);
                h.assertTrue(!zombie.isAlive(), "Incomplete control hit");
                s.xp("swords", before.add(credit).toPlainString());
            }
            p.getServer().getCommands().performPrefixedCommand(p.getServer().createCommandSourceStack(),
                    "skillsadmin xp set " + p.getGameProfile().getName() + " swords 75499");
            s.xp("swords", "75499");
            p.attack(h.spawn(EntityType.ZOMBIE, 2, 2, 2));
            s.xp("swords", BigDecimal.valueOf(75499).add(credit).toPlainString());
            h.assertTrue(s.progress().get(swords).level() == 50, "Hit failed to unlock 50");
            for (int level : new int[]{1, 999, 1000, 1001, 1050, 0, 50}) setLevel(s, "swords", level);
            use(p);
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            p.attack(h.spawn(EntityType.ZOMBIE, 2, 2, 2));
            h.assertTrue(abilities.secondsLeft(p.getUUID(), action) == 0, "Another sword reused preparation");
            setLevel(s, "swords", 50);
            s.messages();
            s.command("skills ability swords serrated_strikes");
            h.assertTrue(s.messages().stream().anyMatch(m -> m.content().getString().contains("preparo")), "No preparation");
            var done = new CompletableFuture<Void>();
            h.runAfterDelay(40, () -> done.complete(null));
            return done;
        }, s -> {
            var p = s.player();
            h.assertTrue(abilities.secondsLeft(p.getUUID(), action) == 0, "Cooldown began during preparation");
            var mob = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
            var nearby = h.spawn(EntityType.ZOMBIE, 2, 2, 3);
            p.attack(mob);
            h.assertTrue(!mob.isAlive() && nearby.getHealth() < 20, "Lethal hit lost area effect");
            h.assertTrue(abilities.secondsLeft(p.getUUID(), action) == 240, "Cooldown started too early");
            h.assertTrue(abilities.isActive(p.getUUID(), action, Instant.now().plusMillis(2500)), "Active window shortened");
            h.assertTrue(!abilities.isActive(p.getUUID(), action, Instant.now().plusSeconds(3)), "Active window too long");
            var factor = field("skillConfig", SkillConfig.class).directPveXpMultiplier();
            s.xp("swords", BigDecimal.valueOf(75500).add(factor.multiply(BigDecimal.valueOf(40))).toPlainString());
        });
    }

    protected void scenario_miningSpeed(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var pos = s.pos();
            p.setItemInHand(HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            setLevel(s, "mining", 50);
            h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            var speed = p.getAttribute(Attributes.BLOCK_BREAK_SPEED);
            var original = speed.getValue();
            var state = h.getLevel().getBlockState(pos);
            float before = state.getDestroyProgress(p, h.getLevel(), pos);
            s.click();
            p.gameMode.handleBlockBreakAction(pos,
                    net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                    Direction.UP, h.getLevel().getMaxBuildHeight(), 1);
            float after = state.getDestroyProgress(p, h.getLevel(), pos);
            h.assertTrue(after > before, "First increment not boosted " + before + "/" + after);
            p.gameMode.handleBlockBreakAction(pos,
                    net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                    Direction.UP, h.getLevel().getMaxBuildHeight(), 2);
            h.assertTrue(speed.getValue() == original, "Interrupted mining leaked speed");
            s.xp("mining", "75500");
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SHOVEL));
            setLevel(s, "excavation", 50);
            h.getLevel().setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
            h.getLevel().setBlockAndUpdate(pos.east(), Blocks.DIRT.defaultBlockState());
            s.command("skills ability excavation giga_drill_breaker");
            h.assertTrue(p.gameMode.destroyBlock(pos), "First Giga action");
            h.assertTrue(h.getLevel().getBlockState(pos.east()).is(Blocks.DIRT), "Giga changed neighbor");
            h.assertTrue(p.getMainHandItem().getDamageValue() == 2, "Wrong Giga durability");
            // At 50 the only eligible dirt treasure pays 80 XP per successful roll.
            var extra = s.progress().get(SkillId.parseUserInput("excavation")).totalXp().intValueExact() - 75620;
            h.assertTrue(extra >= 0 && extra <= 240 && extra % 80 == 0, "Basic or treasure XP drift " + extra);
        });
    }

    protected void scenario_combatAccounting(GameTestHelper h) {
        var expected = field("skillConfig", SkillConfig.class).directPveXpMultiplier().multiply(BigDecimal.valueOf(40)).toPlainString();
        var service = field("progress", PlayerProgressService.class);
        var id = UUID.randomUUID();
        var sequence = h.startSequence();
        visit(h, sequence, id, s -> CompletableFuture.completedFuture(null), s -> {
            var player = s.player();
            player.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            // Even a partially charged attack exceeds 20 HP. Only the HP removed may pay.
            player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(150);
            var stand = h.spawn(EntityType.ARMOR_STAND, 2, 2, 2);
            player.attack(stand);
            player.attack(stand);
            s.xp("swords", "0");
            for (var tag : List.of("bigbangskills_spawner_mob", "bigbangskills_egg_mob",
                    "bigbangskills_nether_portal_mob", "bigbangskills_cotw")) {
                var denied = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                denied.addTag(tag);
                player.attack(denied);
                h.assertTrue(!denied.isAlive(), "No lethal hit for " + tag);
                s.xp("swords", "0");
            }
            var mob = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
            h.assertTrue(mob.getHealth() == 20, "Expected a fresh 20 HP zombie");
            player.attack(mob);
            h.assertTrue(!mob.isAlive(), "Control hit was not lethal");
            s.xp("swords", expected);
        });
        sequence.thenWaitUntil(() -> h.assertTrue(service.progress(id).isEmpty(), "Old profile still cached"));
        visit(h, sequence, id, s -> CompletableFuture.completedFuture(null), s -> s.xp("swords", expected));
        sequence.thenSucceed();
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
            p.causeFallDamage(8, 1, p.damageSources().fall());
            s.xp("acrobatics", "3000");
        });
    }

    protected void scenario_teleport(GameTestHelper h) {
        var action = "unarmed.berserk";
        var abilities = field("abilities", AbilityService.class);
        var preparation = field("preparation", AbilityActivation.class);
        run(h, s -> {
            var p = s.player();
            p.setItemInHand(HAND, ItemStack.EMPTY);
            setLevel(s, "unarmed", 50);
            use(p, InteractionHand.OFF_HAND);
            h.assertTrue(!preparation.interested(p, abilities), "Secondary hand prepared an ability");
            use(p);
            h.assertTrue(preparation.interested(p, abilities), "Empty hand did not prepare");
            var done = new CompletableFuture<Void>();
            h.runAfterDelay(81, () -> done.complete(null));
            return done;
        }, s -> {
            var p = s.player();
            h.assertTrue(!preparation.interested(p, abilities) && abilities.secondsLeft(p.getUUID(), action) == 0,
                    "Expired preparation persisted or consumed a cooldown");
            for (int i = 0; i < 65; i++) p.tick();
            use(p);
            h.assertTrue(preparation.interested(p, abilities), "Missing preparation before teleport");
            boolean moved = p.teleportTo(h.getLevel(), p.getX() + 1, p.getY(), p.getZ(), Set.of(), 0, 0);
            h.assertTrue(moved, "Teleport failed");
            h.assertTrue(!preparation.interested(p, abilities), "Teleport kept preparation");
            use(p);
            var target = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
            p.attack(target);
            h.assertTrue(abilities.isActive(p.getUUID(), action, Instant.now()) && target.getHealth() < 20,
                    "First punch did not activate Berserk");
            p.fallDistance = 8;
            h.assertTrue(p.causeFallDamage(8, 1, p.damageSources().fall()), "Fall did not cause damage");
            s.xp("acrobatics", "0");
            var server = p.getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                    "skillsadmin level set " + p.getGameProfile().getName() + " acrobatics 1000");
            p.invulnerableTime = 0;
            float health = p.getHealth();
            p.fallDistance = 8;
            p.causeFallDamage(8, 1, p.damageSources().fall());
            h.assertTrue(p.getHealth() == health, "Teleport XP veto blocked a trained roll");
            s.xp("acrobatics", "11010000");
        });
    }

    protected void scenario_projectiles(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            for (var item : List.of(Items.BOW, Items.CROSSBOW)) {
                int total = 0;
                String skill = item == Items.BOW ? "archery" : "crossbows";
                for (int distance : new int[]{0,25,50,75}) {
                    var mob = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                    var arrow = new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), p,
                            new ItemStack(Items.ARROW), new ItemStack(item));
                    arrow.setPos(mob.position().add(distance, 0, 0));
                    arrow.setDeltaMovement(0, 0, item == Items.BOW ? 3 : .1);
                    arrowOrigin(arrow);
                    arrow.setPos(mob.position());
                    mob.hurt(p.damageSources().arrow(arrow, p), 40);
                    h.assertTrue(!mob.isAlive(), skill + " shot was not lethal");
                    total += 40 + Math.min(50, distance);
                    s.xp(skill, Integer.toString(total));
                    s.xp("swords", "0");
                }
                // One projectile may pierce two victims, never pay the same victim twice.
                var arrow = new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), p,
                        new ItemStack(Items.ARROW), new ItemStack(item));
                var victim = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                arrow.setPos(victim.position());
                arrow.setDeltaMovement(0, 0, 3);
                arrowOrigin(arrow);
                var source = p.damageSources().arrow(arrow, p);
                victim.hurt(source, 4);
                var id = SkillId.parseUserInput(skill);
                var once = s.progress().get(id).totalXp();
                h.assertTrue(once.compareTo(BigDecimal.valueOf(total)) > 0, "Missing first impact");
                victim.invulnerableTime = 0;
                victim.hurt(source, 40);
                s.xp(skill, once.toPlainString());
                h.spawn(EntityType.ZOMBIE, 2, 2, 2).hurt(source, 40);
                s.xp(skill, once.add(BigDecimal.valueOf(40)).toPlainString());
                var unknown = new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), p,
                        new ItemStack(Items.ARROW), new ItemStack(item));
                h.spawn(EntityType.ZOMBIE, 2, 2, 2).hurt(p.damageSources().arrow(unknown, p), 40);
                s.xp(skill, once.add(BigDecimal.valueOf(40)).toPlainString());
            }
        });
    }

    protected void scenario_fortune(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var level = h.getLevel();
            var pos = s.pos();
            var registry = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            setLevel(s, "mining", 1000);
            int blocks = 0;
            for (var key : List.of(Enchantments.SILK_TOUCH, Enchantments.FORTUNE)) {
                var tool = new ItemStack(Items.DIAMOND_PICKAXE);
                boolean silk = key == Enchantments.SILK_TOUCH;
                tool.enchant(registry.getHolderOrThrow(key), silk ? 1 : 3);
                tool.enchant(registry.getHolderOrThrow(Enchantments.EFFICIENCY), 2);
                var original = tool.get(DataComponents.ENCHANTMENTS);
                p.setItemInHand(HAND, tool);
                var haste = new MobEffectInstance(MobEffects.DIG_SPEED, 600, 0);
                p.addEffect(haste);
                if (silk) use(p);
                for (int i = 0; i < (silk ? 1 : 12); i++) {
                    level.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
                    var state = level.getBlockState(pos);
                    float initial = state.getDestroyProgress(p, level, pos);
                    p.gameMode.handleBlockBreakAction(pos, Action.START_DESTROY_BLOCK, Direction.UP, level.getMaxBuildHeight(), i);
                    float active = state.getDestroyProgress(p, level, pos);
                    h.assertTrue(Math.abs(active - initial * 3) < 0.00001, "Haste or speed lost " + initial + "/" + active);
                    h.assertTrue(p.gameMode.destroyBlock(pos), "Mineral not broken");
                    s.xp("mining", Integer.toString(11010000 + 2400 * ++blocks));
                    h.assertTrue(tool.getDamageValue() == 2 * (i + 1), "Unexpected durability " + tool.getDamageValue());
                    h.assertTrue(p.getEffect(MobEffects.DIG_SPEED).getDuration() == 600
                            && original.equals(tool.get(DataComponents.ENCHANTMENTS))
                            && state.getDestroyProgress(p, level, pos) == initial, "Temporary mining effects leaked");
                    var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(pos), e -> e.getItem().is(silk ? Items.DIAMOND_ORE : Items.DIAMOND));
                    var quantities = drops.stream().map(d -> d.getItem().getCount()).toList();
                    int expected = java.nio.file.Files.exists(java.nio.file.Path.of("drop-limits")) ? (silk ? 1 : 2) : 3;
                    h.assertTrue(quantities.size() == expected && quantities.stream().distinct().count() == 1
                            && quantities.getFirst() <= (silk ? 1 : 4), "Expected " + expected + " identical stacks " + quantities);
                    System.getLogger("BigBangSkills").log(System.Logger.Level.INFO,
                            "LootTest silk=" + silk + " first=" + initial + " boosted=" + active
                            + " stacks=" + quantities + " wear=" + tool.getDamageValue());
                    drops.forEach(net.minecraft.world.entity.Entity::discard);
                }
            }
            setLevel(s, "mining", 0);
        });
    }

    private void land(Session s, int distance, float health) {
        var p = s.player();
        p.invulnerableTime = 0;
        p.fallDistance = distance;
        p.causeFallDamage(distance, 1, p.damageSources().fall());
        s.h().assertTrue(p.getHealth() == health, "Health after fall " + distance + " was " + p.getHealth() + " expected " + health);
    }

    protected void scenario_fallRoute(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            for (int i = 0; i < 65; i++) p.tick();
            setLevel(s, "acrobatics", 1000);
            var acro = field("acrobatics", com.bigbangcraft.bigbangskills.common.skill.AcrobaticsEngine.class);
            var repeats = acro.repeatedLandings();
            land(s, 8, 20);
            land(s, 8, 20);
            s.xp("acrobatics", "11016000");
            for (int step = 1; step <= 4; step++) {
                p.setPos(Vec3.atCenterOf(s.pos().offset(step % 2, 0, step / 2)));
                land(s, 8, 20);
            }
            h.assertTrue(acro.repeatedLandings() == repeats + 1, "A different landing counted as repeated");
            s.xp("acrobatics", "11028000");
            var boots = new ItemStack(Items.DIAMOND_BOOTS);
            boots.enchant(h.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .getHolderOrThrow(Enchantments.FEATHER_FALLING), 4);
            p.setItemSlot(EquipmentSlot.FEET, boots);
            land(s, 8, 20);
            s.xp("acrobatics", "11034000");
            p.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
            land(s, 13, 17);
            p.setShiftKeyDown(true);
            p.setPose(net.minecraft.world.entity.Pose.CROUCHING);
            land(s, 13, 17);
            s.xp("acrobatics", "11046000");
            // One synchronous landing in the opt-in experiment. Restore the process setting even on failure.
            String filter = "bigbangskills.testing.filterRepeatedFalls";
            var original = System.setProperty(filter, "true");
            try {
                land(s, 13, 17);
                s.xp("acrobatics", "11046000");
                p.setPos(p.position().add(0, 0, 2));
                land(s, 13, 17);
                s.xp("acrobatics", "11052000");
            } finally {
                if (original == null) System.clearProperty(filter);
                else System.setProperty(filter, original);
            }
            setLevel(s, "acrobatics", 0);
        });
    }

    protected void scenario_mixedAxe(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var abilities = field("abilities", AbilityService.class);
            setLevel(s, "axes", 50);
            setLevel(s, "woodcutting", 50);
            p.setItemInHand(HAND, new ItemStack(Items.IRON_AXE));
            p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(300);
            use(p);
            h.getLevel().setBlockAndUpdate(s.pos(), Blocks.OAK_LOG.defaultBlockState());
            h.assertTrue(p.gameMode.destroyBlock(s.pos()), "No mixed axe break");
            s.xp("woodcutting", "75570");
            var denied = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
            denied.addTag("bigbangskills_spawner_mob");
            p.attack(denied);
            s.xp("axes", "75500");
            h.assertTrue(abilities.secondsLeft(p.getUUID(), "axes.skull_splitter") == 0
                    && abilities.secondsLeft(p.getUUID(), "woodcutting.tree_feller") == 0, "Wrong axe cost");
            var target = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
            var nearby = h.spawn(EntityType.ZOMBIE, 2, 2, 3);
            var pet = h.spawn(EntityType.WOLF, 2, 2, 2);
            pet.tame(p);
            var health = pet.getHealth();
            p.attack(target);
            h.assertTrue(abilities.secondsLeft(p.getUUID(), "axes.skull_splitter") == 240
                    && nearby.getHealth() < 20 && pet.getHealth() == health, "Wrong axe target or area");
            var xp = field("skillConfig", SkillConfig.class).directPveXpMultiplier().multiply(BigDecimal.valueOf(40));
            s.xp("axes", BigDecimal.valueOf(75500).add(xp).toPlainString());
        });
    }

    protected void scenario_closeRanking(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var held = new ItemStack(Items.IRON_SWORD);
            p.setItemInHand(HAND, held);
            setLevel(s, "swords", 1); // force a cold ranking
            s.command("skills");
            var menu = p.containerMenu;
            var title = s.title(2);
            for (var type : ClickType.values()) if (type != ClickType.PICKUP) menu.clicked(2, 0, type, p);
            menu.clicked(2, 1, ClickType.PICKUP, p);
            menu.clicked(-999, 0, ClickType.QUICK_CRAFT, p);
            menu.clicked(2, 1, ClickType.QUICK_CRAFT, p);
            menu.clicked(-999, 2, ClickType.QUICK_CRAFT, p);
            h.assertTrue(p.containerMenu == menu && title.equals(s.title(2)) && p.getMainHandItem() == held
                    && menu.getCarried().isEmpty() && !menu.canDragTo(menu.getSlot(2)), "Dashboard moved items or navigated");
            s.slot(2);
            h.assertTrue(s.title(22).contains("Carregando"), "Did not catch pending ranking " + s.title(22));
            p.closeContainer();
            var delivered = new CompletableFuture<Void>();
            s.command("skills top");
            s.waitForMessage("Top · Poder geral", delivered);
            return delivered;
        }, s -> {
            var p = s.player();
            h.assertTrue(p.containerMenu == p.inventoryMenu && p.getMainHandItem().is(Items.IRON_SWORD),
                    "Delayed ranking reopened or inventory changed");
            s.xp("swords", "1020");
        });
    }

    private List<Arrow> fire(Session s, boolean multishot) {
        var p = s.player();
        var level = s.h().getLevel();
        var weapon = new ItemStack(Items.CROSSBOW);
        var enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        weapon.enchant(enchantments.getHolderOrThrow(multishot ? Enchantments.MULTISHOT : Enchantments.PIERCING), 1);
        p.setItemInHand(HAND, weapon);
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW));
        var crossbow = (CrossbowItem) weapon.getItem();
        crossbow.releaseUsing(weapon, level, p, 0);
        crossbow.performShooting(level, p, HAND, weapon, 3.15f, 0, null);
        var arrows = level.getEntitiesOfClass(Arrow.class, p.getBoundingBox().inflate(2), a -> a.getOwner() == p);
        s.h().assertTrue(arrows.size() == (multishot ? 3 : 1), "Shot count " + arrows.size());
        s.h().assertTrue(p.getOffhandItem().isEmpty(), "Wrong ammunition cost");
        for (var arrow : arrows) {
            arrow.tick(); // capture through the mixin before moving the player
            s.h().assertTrue(arrow.getPierceLevel() == (multishot ? 0 : 1), "Piercing level");
        }
        p.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
        p.setPos(p.position().add(5, 0, 0));
        return arrows;
    }

    protected void scenario_arrowFlight(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var level = h.getLevel();
            setLevel(s, "crossbows", 50);
            int balance = 75500;
            for (boolean multi : List.of(true, false)) {
                var arrows = fire(s, multi);
                var shot = arrows.getFirst();
                var hit = new BlockHitResult(shot.position(), Direction.UP, s.pos(), false);
                shot.setDeltaMovement(0, -1, 0);
                h.assertTrue(!bounce(shot, hit), "Head-on hit bounced");
                shot.setDeltaMovement(1, -.5, 0);
                h.assertTrue(bounce(shot, hit) && shot.getDeltaMovement().equals(new Vec3(.75, .375, 0)),
                        "First ricochet did not reflect with 75% velocity");
                h.assertTrue(!bounce(shot, hit), "Too many ricochets at rank one");
                for (var arrow : arrows) {
                    var origin = field("arrowOrigins", Map.class).get(arrow.getUUID());
                    h.assertTrue(origin instanceof ArrowOrigin, "Arrow tick did not register the shot");
                    var start = ((ArrowOrigin) origin).position();
                    for (int i = 0; i <= arrow.getPierceLevel(); i++) {
                        var victim = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
                        victim.setPos(start.add(25, 0, 0));
                        arrow.setPos(victim.position());
                        arrowOrigin(arrow); // later ticks cannot replace the origin
                        victim.hurt(p.damageSources().arrow(arrow, p), 40);
                        s.xp("crossbows", Integer.toString(balance += 65));
                    }
                    arrow.discard();
                }
            }
            s.xp("swords", "0");
            // A matching UUID at a different dimension, a veto or an expired shot cannot pay.
            var arrow = new Arrow(level, p, new ItemStack(Items.ARROW), new ItemStack(Items.CROSSBOW));
            var origin = ArrowOrigin.capture(arrow, p);
            var foreign = level.getServer().getLevel(Level.NETHER);
            h.assertTrue(foreign != null && foreign != level, "Missing second dimension");
            var entries = new HashMap<UUID, ArrowOrigin>();
            var target = h.spawn(EntityType.ZOMBIE, 2, 2, 2);
            for (var invalid : List.of(
                    new ArrowOrigin(origin.position(), origin.expiresAt(), 1, true, p.getUUID(), true, foreign, new HashSet<>()),
                    new ArrowOrigin(origin.position(), level.getGameTime(), 1, true, p.getUUID(), true, level, new HashSet<>()),
                    new ArrowOrigin(origin.position(), origin.expiresAt(), 1, false, p.getUUID(), true, level, new HashSet<>()))) {
                entries.put(arrow.getUUID(), invalid);
                h.assertTrue(!ArrowOrigin.claim(entries, arrow, target) && invalid.paid().isEmpty(), "Invalid shot consumed a claim");
            }
        });
    }

    protected void scenario_sessionBoundary(GameTestHelper h) {
        var id = UUID.randomUUID();
        var preparation = field("preparation", AbilityActivation.class);
        var abilities = field("abilities", AbilityService.class);
        var service = field("progress", PlayerProgressService.class);
        var sequence = h.startSequence();
        visit(h, sequence, id, s -> CompletableFuture.completedFuture(null), s -> {
            setLevel(s, "swords", 50);
            var p = s.player();
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            use(p);
            h.assertTrue(preparation.interested(p, abilities), "Preparation before logout missing");
        });
        sequence.thenWaitUntil(() -> h.assertTrue(service.progress(id).isEmpty(), "Still connected"));
        visit(h, sequence, id, s -> CompletableFuture.completedFuture(null), s -> {
            var p = s.player();
            s.xp("swords", "75500");
            p.setItemInHand(HAND, new ItemStack(Items.IRON_SWORD));
            h.assertTrue(!preparation.interested(p, abilities), "Reconnected with preparation");
            use(p);
            h.assertTrue(preparation.interested(p, abilities), "Preparation before death missing");
            p.kill();
            preparation.tick(p.getServer(), abilities);
            h.assertTrue(!p.isAlive() && !preparation.interested(p, abilities)
                    && abilities.secondsLeft(id, "swords.serrated_strikes") == 0, "Preparation survived death or was charged");
        });
        sequence.thenSucceed();
    }

    protected void scenario_seeds(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var pos = s.pos();
            var level = h.getLevel();
            p.setItemInHand(HAND, new ItemStack(Items.WHEAT_SEEDS, 3));
            level.setBlockAndUpdate(pos, Blocks.COBBLESTONE.defaultBlockState());
            s.click();
            h.assertTrue(level.getBlockState(pos).is(Blocks.COBBLESTONE) && p.getMainHandItem().getCount() == 3, "Seeds below rank");
            setLevel(s, "herbalism", 1000);
            s.click();
            h.assertTrue(level.getBlockState(pos).is(Blocks.MOSSY_COBBLESTONE) && p.getMainHandItem().getCount() == 2, "Seed debit");
            var seeds = p.getMainHandItem();
            p.setItemInHand(InteractionHand.OFF_HAND, seeds);
            p.setItemInHand(HAND, new ItemStack(Items.IRON_HOE));
            level.setBlockAndUpdate(pos.below(), Blocks.FARMLAND.defaultBlockState());
            var wheat = (CropBlock) Blocks.WHEAT;
            level.setBlockAndUpdate(pos, wheat.getStateForAge(7));
            use(p);
            h.assertTrue(p.gameMode.destroyBlock(pos), "Wheat remained intact");
            h.assertTrue(level.getBlockState(pos).is(Blocks.WHEAT) && wheat.getAge(level.getBlockState(pos)) == 0,
                    "Green Thumb did not plant age zero");
            h.assertTrue(seeds.getCount() == 1, "Replant did not consume one actual seed");
            h.assertTrue(field("abilities", AbilityService.class).secondsLeft(p.getUUID(), "herbalism.green_terra") == 240,
                    "Green Terra did not use the first mature plant");
            s.xp("herbalism", "11010050");
            level.setBlockAndUpdate(pos, wheat.getStateForAge(7));
            h.assertTrue(p.gameMode.destroyBlock(pos), "Second harvest");
            s.xp("herbalism", "11010100");
            h.assertTrue(p.getOffhandItem().isEmpty(), "Second seed still present");
            p.setItemInHand(HAND, new ItemStack(Items.BROWN_MUSHROOM, 2));
            level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
            s.click();
            h.assertTrue(level.getBlockState(pos).is(Blocks.DIRT) && p.getMainHandItem().getCount() == 2,
                    "Conversion without red mushroom");
            if (java.nio.file.Files.exists(java.nio.file.Path.of("drop-limits"))) {
                p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.RED_MUSHROOM, 3));
                s.click();
                h.assertTrue(level.getBlockState(pos).is(Blocks.MYCELIUM) && p.getMainHandItem().getCount() == 1
                        && p.getOffhandItem().getCount() == 2, "Shroom Thumb cost or block");
            }
            setLevel(s, "herbalism", 0);
        });
    }

    protected void scenario_pets(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var level = h.getLevel();
            p.setShiftKeyDown(true);
            p.setPose(net.minecraft.world.entity.Pose.CROUCHING);
            p.setItemInHand(HAND, new ItemStack(Items.BONE, 30));
            leftClick(p, s.pos());
            h.assertTrue(p.getMainHandItem().getCount() == 30, "Charged below level");
            setLevel(s, "taming", 1);
            for (int i = 0; i < 3; i++) leftClick(p, s.pos());
            var wolves = level.getEntitiesOfClass(net.minecraft.world.entity.animal.Wolf.class,
                    p.getBoundingBox().inflate(4), pet -> pet.getOwner() == p && pet.getTags().contains("bigbangskills_cotw"));
            h.assertTrue(wolves.size() == 2 && p.getMainHandItem().getCount() == 10,
                    "Call of the Wild pets/bones " + wolves.size() + "/" + p.getMainHandItem().getCount());
            s.xp("taming", "1020");
            var pet = wolves.getFirst();
            s.messages();
            inspectPet(p, pet);
            h.assertTrue(s.messages().stream().anyMatch(m -> m.overlay() && m.content().getString()
                    .contains(p.getGameProfile().getName())), "Lore did not show pet owner");
            p.setShiftKeyDown(false);
            p.setPose(net.minecraft.world.entity.Pose.STANDING);
            s.messages();
            inspectPet(p, pet);
            h.assertTrue(s.messages().isEmpty(), "Lore without crouching");
            for (int n : new int[]{349, 350}) {
                setLevel(s, "taming", n);
                pet.invulnerableTime = 0;
                pet.setHealth(10);
                pet.hurt(p.damageSources().magic(), 2);
                h.assertTrue(pet.getHealth() == (n == 349 ? 8 : 10), "Holy Hound health " + n + "/" + pet.getHealth());
            }
            setLevel(s, "taming", 0);
        });
    }

    protected void scenario_terrain(GameTestHelper h) {
        run(h, s -> {
            var p = s.player();
            var level = h.getLevel();
            var pos = s.pos();
            level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState());
            leftClick(p, pos);
            h.assertTrue(level.getBlockState(pos).is(Blocks.STONE_BRICKS), "Cracked brick before rank");
            setLevel(s, "unarmed", 1);
            leftClick(p, pos);
            h.assertTrue(level.getBlockState(pos).is(Blocks.CRACKED_STONE_BRICKS), "Brick not cracked");
            s.xp("unarmed", "1020");
            var hook = new net.minecraft.world.entity.projectile.FishingHook(p, level, 0, 0);
            pos = pos.above(2);
            hook.setPos(Vec3.atCenterOf(pos));
            level.setBlockAndUpdate(pos, Blocks.ICE.defaultBlockState());
            level.setBlockAndUpdate(pos.east(), Blocks.ICE.defaultBlockState());
            level.setBlockAndUpdate(pos.east(2), Blocks.ICE.defaultBlockState());
            level.setBlockAndUpdate(pos.below(3), Blocks.WATER.defaultBlockState());
            setLevel(s, "fishing", 49);
            ice(hook);
            h.assertTrue(level.getBlockState(pos).is(Blocks.ICE), "Ice fishing before rank");
            setLevel(s, "fishing", 50);
            p.setGameMode(GameType.CREATIVE);
            ice(hook);
            h.assertTrue(level.getBlockState(pos).is(Blocks.ICE), "Ice fishing in creative");
            p.setGameMode(GameType.SURVIVAL);
            ice(hook);
            h.assertTrue(level.getBlockState(pos).is(Blocks.WATER) && level.getBlockState(pos.east()).is(Blocks.WATER)
                    && level.getBlockState(pos.east(2)).is(Blocks.ICE), "Ice fishing radius");
            s.xp("fishing", "75500");
        });
    }

    protected void scenario_splitRecovery(GameTestHelper h) {
        var service = field("progress", PlayerProgressService.class);
        var check = new SplitRecovery();
        var sequence = h.startSequence();
        var failures = service.status().saveFailures();
        visit(h, sequence, check.player(), s -> {
            h.assertTrue("SQLITE".equals(service.status().driver()), "Expected SQLite");
            return check.rejectRepair();
        }, s -> {
            var level = h.getLevel();
            level.setBlockAndUpdate(s.pos(), Blocks.FURNACE.defaultBlockState());
            var furnace = (FurnaceBlockEntity) level.getBlockEntity(s.pos());
            furnace.setItem(2, new ItemStack(Items.IRON_INGOT));
            var slot = new FurnaceResultSlot(s.player(), furnace, 2, 0, 0);
            slot.onTake(s.player(), slot.remove(1));
            s.xp("mining", "12.5");
            s.xp("repair", "12.5");
            s.xp("smelting", "0");
            // visit disconnects the real ServerPlayer, which starts the write.
        });
        var released = new CompletableFuture<Void>();
        sequence.thenWaitUntil(() -> h.assertTrue(service.status().saveFailures() > failures
                        && service.status().lastFailedFlush().contains("GameTest second parent"),
                "No failed second parent on logout"))
                .thenExecute(() -> check.confirmMiningAndRelease().whenComplete((ignored, failure) -> {
                    if (failure == null) released.complete(null);
                    else released.completeExceptionally(failure);
                }))
                .thenWaitUntil(() -> h.assertTrue(released.isDone(), "Still checking first parent"))
                .thenExecute(released::join)
                .thenWaitUntil(() -> h.assertTrue(service.status().databaseHealthy() && service.status().pendingOperations() == 0,
                        "Waiting for automatic replay"));
        visit(h, sequence, check.player(), s -> check.confirmBoth(), s -> {
            s.xp("mining", "12.5");
            s.xp("repair", "12.5");
            s.xp("smelting", "0");
        });
        sequence.thenSucceed();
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
