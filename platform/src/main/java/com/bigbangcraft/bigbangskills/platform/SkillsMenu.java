package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.leaderboard.Rankings;
import com.bigbangcraft.bigbangskills.common.progression.PowerLevelCalculator;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.BiFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.MenuProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;

import static com.bigbangcraft.bigbangskills.common.skill.SkillCard.*;
import static net.minecraft.ChatFormatting.*;

public record SkillsMenu(ServerPlayer player, PlayerProgressService service, SkillRegistry registry,
                         SkillConfig config, SkillFormulaConfig formulas, AbilityService abilities, AbilityActivation preparation,
                         Consumer<Consumer<List<Track>>> pokemon, Presentation presentation) {
    public record Presentation(MenuType<?> type, BiFunction<MenuProvider, CompoundTag, MenuProvider> wrap) {}
    public record Journal(List<String> summary, List<String> entries, boolean more) {}
    public record Track(String id, String label, String status, String guide, String resource, boolean keys, int level, int xp, int floor, Integer next, java.util.function.BiConsumer<Integer, Consumer<Journal>> journal) {}

    private static final String[] ORDER = {
            "mining", "woodcutting", "excavation", "herbalism", "fishing", "taming", "acrobatics",
            "swords", "axes", "archery", "crossbows", "maces", "tridents", "unarmed",
            "spears", "alchemy", "repair", "salvage", "smelting"
    };
    private static final Item[] ICONS = {
            Items.DIAMOND_PICKAXE, Items.OAK_LOG, Items.IRON_SHOVEL, Items.WHEAT, Items.FISHING_ROD, Items.BONE, Items.FEATHER,
            Items.IRON_SWORD, Items.IRON_AXE, Items.BOW, Items.CROSSBOW, Items.MACE, Items.TRIDENT, Items.LEATHER,
            Items.POINTED_DRIPSTONE, Items.BREWING_STAND, Items.ANVIL, Items.GRINDSTONE, Items.FURNACE
    };

    public int open() {
        if (!ClassicGate.access().admits(player.getUUID())) return 0;
        if (service == null || service.progress(player.getUUID()).isEmpty()) {
            var page = new Page("Perfil de Skills", null);
            page.button(22, Items.CLOCK, YELLOW, "Tentar novamente", () -> command("skills"),
                    service == null ? "Serviço indisponível" : "Perfil carregando…");
            page.show();
            return 1;
        }
        home();
        return 1;
    }

    private void command(String command) {
        player.closeContainer();
        player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    private boolean hasCommand(String name) {
        var node = player.getServer().getCommands().getDispatcher().getRoot().getChild(name);
        return node != null && node.canUse(player.createCommandSourceStack());
    }

    private void guide() {
        var page = new Page("Guia de progressão", this::home);
        page.info(4, Items.BOOK, AQUA, "Como evoluir", "Pratique ações válidas em campo. O XP total é acumulado. A barra mede só o nível atual.",
                "Habilidades derivadas usam a média das principais. Abra cada ficha para ver os requisitos.");
        page.button(19, Items.MAP, GOLD, "Resumo", () -> command("skills status"), "Níveis e XP no chat");
        page.button(21, Items.COMPASS, GOLD, "Minha posição", () -> command("skills rank"), "Posições no chat");
        page.button(23, Items.CLOCK, AQUA, "Recargas", this::cooldowns, "Veja o estado das ativas");
        page.button(25, Items.PAPER, AQUA, "Comandos", () -> command("skills ajuda"), "Atalhos no chat");
        page.show();
    }

    private void cooldowns() {
        var profile = service.progress(player.getUUID()).orElse(null);
        if (profile == null) { open(); return; }
        var page = new Page("Recargas", this::guide);
        page.button(2, Items.CLOCK, GOLD, "Atualizar", this::cooldowns, "Tempos ao abrir a página");
        page.button(6, Items.PAPER, AQUA, "Lista no chat", () -> command("skills recargas"), "/skills recargas");
        var id = player.getUUID();
        var now = Instant.now();
        int slot = 9;
        for (int i = 0; i < ORDER.length; i++) {
            var skill = registry.get(SkillId.parse("bigbangskills:" + ORDER[i])).orElseThrow();
            var state = profile.get(skill.id());
            if (state == null) continue;
            var icon = ICONS[i];
            for (var ability : DefaultAbilityCatalog.all().getOrDefault(skill.id(), List.of())) {
                if (ability.type() != AbilityType.ACTIVE) continue;
                long seconds = abilities.secondsLeft(id, ability.id());
                String status = !config.available(ability, formulas) || !abilities.available() ? "Desativada"
                        : state.level() < ability.unlockLevel() ? "Requer Nv. " + ability.unlockLevel()
                        : abilities.isActive(id, ability.id(), now) ? "Em uso"
                        : preparation.prepared(player, ability) ? "Em preparo"
                        : seconds > 0 ? "Em recarga · " + seconds + " s" : "Sem recarga";
                page.button(slot++, icon, AQUA, name("bigbangskills.ability." + ability.id()),
                        () -> details(skill, icon, this::cooldowns), status, name(skill.nameKey()) + " · Nv. " + state.level());
            }
        }
        if (slot == 9) page.info(22, Items.GRAY_DYE, GRAY, "Sem habilidades ativas");
        page.show();
    }

    private void home() {
        var profile = service.progress(player.getUUID()).orElse(null);
        if (profile == null) { player.closeContainer(); return; }
        var page = new Page("Skills · Clássicas", null);
        long power = PowerLevelCalculator.power(profile, registry);
        page.button(2, Items.NETHER_STAR, GOLD, "Poder geral · " + power, () -> { if (presentation != null && hasCommand("mctop")) command("mctop"); else ranking(null, Items.NETHER_STAR, 1); },
                "Classificação geral", "Soma dos níveis das principais habilitadas.", "/skills top");
        page.button(4, Items.BOOK, GOLD, "Guia e recargas", this::guide, "Resumo e posições", "Comandos no chat");
        if (pokemon != null) page.button(6, Items.ENDER_EYE, LIGHT_PURPLE, "Pokémon · Beta", this::tracks, "Ver as sete trilhas", "Nível, XP e recursos");
        for (int i = 0; i < ORDER.length; i++) {
            var id = SkillId.parse("bigbangskills:" + ORDER[i]);
            var skill = registry.get(id).orElseThrow();
            var state = profile.get(id);
            int slot = 10 + (i / 7) * 9 + i % 7 + (i >= 14 ? 1 : 0);
            if (state == null) {
                page.info(slot, Items.GRAY_DYE, GRAY, name(skill.nameKey()), "Dados indisponíveis");
                continue;
            }
            var icon = ICONS[i];
            var lines = overview(skill, state, a -> config.available(a, formulas));
            var now = Instant.now();
            DefaultAbilityCatalog.all().get(id).stream()
                    .filter(a -> a.type() == AbilityType.ACTIVE && abilities.isActive(player.getUUID(), a.id(), now))
                    .forEach(a -> lines.add("Em uso · " + name("bigbangskills.ability." + a.id())));
            page.button(slot, icon, skill.enabled() ? AQUA : GRAY, name(skill.nameKey()) + " · Nv. " + state.level(),
                    () -> details(skill, icon), lines.toArray(String[]::new));
        }
        page.show();
    }

    private void details(SkillDefinition skill, Item icon) {
        details(skill, icon, this::home);
    }

    private void details(SkillDefinition skill, Item icon, Runnable back) {
        var state = service.progress(player.getUUID()).map(p -> p.get(skill.id())).orElse(null);
        if (state == null) { home(); return; }
        int level = state.level();
        var page = new Page(name(skill.nameKey()) + " · Beta", back);
        var rule = config.rule(skill.id());
        page.info(4, icon, AQUA, name(skill.nameKey()) + " · Nv. " + level, overview(skill, state, a -> config.available(a, formulas)).toArray(String[]::new));
        page.info(2, Items.MAP, GOLD, "Regras de combate", "PvE " + (rule.pve() ? "sim" : "não"),
                "PvP " + (rule.pvp() ? "sim" : "não"), "A área pode limitar efeitos.");
        page.info(6, Items.BOOK, GOLD, "Como ler", "Verde · passiva liberada", "Azul · ativável", "Cinza · bloqueada", "Chance base considera força máxima.", "/skills " + skill.id().path());
        var list = DefaultAbilityCatalog.all().get(skill.id()).stream()
                .sorted(Comparator.comparingInt(AbilityDefinition::unlockLevel)).toList();
        for (int i = 0; i < list.size(); i++) {
            var a = list.get(i);
            boolean active = a.type() == AbilityType.ACTIVE;
            boolean running = active && abilities.isActive(player.getUUID(), a.id(), Instant.now());
            int rank = a.rankForLevel(level);
            var roll = chance(a, level, formulas);
            double reduction = a.id().equals("mining.demolitions_expertise") && rank > 0
                    ? new BlastMiningEngine(formulas).damageReductionPercent(rank) : -1;
            long remaining = active ? abilities.secondsLeft(player.getUUID(), a.id()) : 0;
            boolean paused = !skill.enabled() || !config.available(a, formulas) || active && !abilities.available()
                    || reduction == 0 || roll.orElse(1) <= 0;
            var lore = new ArrayList<String>();
            lore.add(paused ? "Desativada" : rank == 0 ? "Bloqueada" : running ? "Em uso"
                    : active && preparation.prepared(player, a) ? "Em preparo"
                    : remaining > 0 ? "Em recarga · " + remaining + " s" : active ? "Ativável" : "Passiva liberada");
            lore.add(active ? "Ativa" : "Passiva");
            lore.add("Nv. " + a.unlockLevel() + " · Grau " + rank + "/" + a.rankUnlockLevels().size());
            if (rank > 0 && rank < a.rankUnlockLevels().size()) lore.add("Próximo grau · Nv. " + a.rankUnlockLevels().get(rank));
            if (reduction >= 0) lore.add("Redução na própria TNT " + number(BigDecimal.valueOf(reduction)) + "%");
            else lore.add(effect(a));
            if (a.id().equals("excavation.giga_drill_breaker")) {
                lore.add("XP básico ×" + number(BigDecimal.valueOf(formulas.value("excavation.giga_drill_xp_multiplier"))));
                if (!SkillConfig.chainsEnabled()) lore.add("Sem quebra em área.");
            }
            if (a.id().equals("mining.blast_mining") && rank > 0) {
                var blast = new BlastMiningEngine(formulas);
                lore.add("Bônus de minério " + number(BigDecimal.valueOf(blast.oreBonusPercent(rank))) + "%");
                lore.add("Raio " + number(BigDecimal.valueOf(blast.radius(rank))) + " blocos");
            }
            if (!paused || roll.orElse(1) == 0) roll.ifPresent(v -> lore.add("Chance base " + number(BigDecimal.valueOf(Math.min(100, v)).setScale(3, java.math.RoundingMode.HALF_UP)) + "%"));
            if (a.id().equals("salvage.arcane_salvage") && rank > 0) {
                double full = formulas.value("salvage.arcane_salvage_enchant_loss_enabled") <= 0 ? 100
                        : formulas.value("salvage.arcane_salvage_full_rank_" + Math.min(rank, 8));
                lore.add("Integral " + number(BigDecimal.valueOf(full)) + "%");
            }
            if (active && !paused) {
                long duration = config.abilityDuration(a, level, formulas).getSeconds();
                if (!a.id().equals("mining.blast_mining")) {
                    lore.add("Clique direito para preparar.");
                    lore.add("Use a ferramenta em até 4 s.");
                } else {
                    lore.add("Comando ativa na hora.");
                    lore.add("Agache e clique na TNT");
                    lore.add("com picareta ou detonador.");
                }
                lore.add("Dura " + duration + "s · Recarga " + config.abilityCooldown(a).getSeconds() + "s");
                if (config.abilityOnlyWhenSneaking()) lore.add(a.id().equals("mining.blast_mining")
                        ? "Agache para usar o comando." : "Agache para preparar.");
                lore.add("/skills ability " + skill.id().path() + " " + a.id().split("\\.")[1]);
            }
            boolean locked = paused || rank == 0;
            int slot = 9 + 9 * (i / 5) + i % 5 + (9 - Math.min(5, list.size() - i / 5 * 5)) / 2;
            page.info(slot, locked ? Items.GRAY_DYE : running ? Items.NETHER_STAR : remaining > 0 ? Items.CLOCK : active ? Items.LIGHT_BLUE_DYE : Items.LIME_DYE,
                    locked ? GRAY : remaining > 0 && !running ? YELLOW : active ? AQUA : GREEN, name("bigbangskills.ability." + a.id()), lore.toArray(String[]::new));
        }
        if (PowerLevelCalculator.counts(skill)) page.button(44, Items.GOLD_INGOT, GOLD, "Classificação",
                () -> { if (presentation != null && hasCommand("mctop")) command("mctop " + skill.id().path()); else ranking(skill, icon, 1); }, "Posições por XP", "/skills top " + skill.id().path());
        page.show();
    }

    private void ranking(SkillDefinition skill, Item icon, int requested) {
        Runnable back = skill == null ? this::home : () -> details(skill, icon);
        var loading = loading(back);
        var server = player.getServer();
        var access = ClassicGate.access();
        service.rankings(ProgressionScope.server("default"), access).whenComplete((data, error) -> server.execute(() -> {
            if (!loading.current() || access != ClassicGate.access()) return;
            var title = skill == null ? "Poder geral" : name(skill.nameKey());
            var page = new Page("Top · " + title, back);
            if (error != null) {
                System.getLogger("BigBangSkills").log(System.Logger.Level.WARNING, "ranking.unavailable", error);
                page.info(22, Items.PAPER, GRAY, "Classificação indisponível");
            } else {
                var board = skill == null ? data.overall() : data.skills().get(skill.id());
                int index = Math.min(requested, board.pages());
                int rank = board.position(player.getUUID());
                var age = Math.max(0, java.time.Duration.between(data.asOf(), Instant.now()).getSeconds());
                var position = rank == 0 ? "Você ainda não pontuou." : "Sua posição · #" + rank + " de " + board.size();
                page.info(4, icon, GOLD, "Página " + index + "/" + board.pages(), position, "Atualizado há " + age + " s");
                if (board.size() == 0) page.info(22, Items.PAPER, GRAY, "Sem registros");
                int i = 0;
                for (var row : board.page(index)) {
                    int place = board.position(row.player());
                    var username = SkillChat.playerName(server, row.player(), SkillMessages.PT_BR);
                    var color = row.player().equals(player.getUUID()) ? GREEN : place <= 3 ? GOLD : WHITE;
                    page.info(11 + i % 5 + i / 5 * 9, place <= 3 ? Items.GOLD_INGOT : Items.IRON_INGOT,
                            color, place + "º " + username, (skill == null ? "Poder " : "Nível ") + row.level(), number(row.xp()) + " XP");
                    i++;
                }
                if (index > 1) page.button(38, Items.ARROW, AQUA, "Anterior", () -> ranking(skill, icon, index - 1));
                if (index < board.pages()) page.button(42, Items.ARROW, AQUA, "Próxima", () -> ranking(skill, icon, index + 1));
                int mine = Math.ceilDiv(rank, Rankings.PAGE_SIZE);
                if (rank > 0 && mine != index) page.button(44, Items.COMPASS, GREEN, "Minha posição", () -> ranking(skill, icon, mine));
            }
            page.show();
        }));
    }

    private Page loading(Runnable back) {
        var page = new Page("Consultando...", back);
        page.info(22, Items.CLOCK, AQUA, "Carregando...");
        page.show();
        return page;
    }

    private void tracks() {
        var loading = loading(this::home);
        pokemon.accept(rows -> {
            if (!loading.current()) return;
            var page = new Page("Habilidades Pokémon", this::home);
            if (rows.isEmpty()) page.button(22, Items.GRAY_DYE, GRAY, "Tentar novamente", this::tracks,
                    "Consulta indisponível. A extensão pode estar desligada.");
            else if (rows.getFirst().keys()) page.button(4, Items.TRIPWIRE_HOOK, GOLD, "Chaves de teste", () -> command("skills pokemon chaves"), "Consultar no chat");
            for (int i = 0; i < rows.size(); i++) {
                var track = rows.get(i);
                var icon = switch (track.id()) {
                    case "evolutionist" -> Items.AMETHYST_SHARD;
                    case "pokeangler" -> Items.FISHING_ROD;
                    case "bond" -> Items.HEART_OF_THE_SEA;
                    case "hunter" -> Items.COMPASS;
                    case "breeder" -> Items.EGG;
                    case "trainer" -> Items.TARGET;
                    default -> Items.SPYGLASS;
                };
                var lines = new ArrayList<>(progress(BigDecimal.valueOf(track.xp()), BigDecimal.valueOf(track.floor()),
                        track.next() == null ? null : BigDecimal.valueOf(track.next())));
                lines.add(0, track.status());
                String title = track.label() + " · Nv. " + track.level();
                int slot = 10 + i / 4 * 9 + i % 4 * 2;
                page.button(slot, icon, LIGHT_PURPLE, title, () -> track(track, icon, lines, 1), lines.toArray(String[]::new));
            }
            page.show();
        });
    }

    private void track(Track track, Item icon, List<String> lines, int pageNumber) {
        var loading = loading(this::tracks);
        track.journal().accept(pageNumber, journal -> {
            if (!loading.current()) return;
            var detail = new Page(track.label() + " · " + pageNumber, this::tracks);
            String base = "skills pokemon " + track.id();
            detail.info(4, icon, LIGHT_PURPLE, track.label() + " · Nv. " + track.level(), lines.toArray(String[]::new));
            detail.info(10, Items.BOOK, AQUA, "Como ganhar XP", track.guide(),
                    "Até 2 ações por minuto e 720 XP ao dia.");
            detail.info(12, Items.SPYGLASS, AQUA, "Recursos", track.resource());
            detail.info(14, Items.CLOCK, GOLD, "Progresso e recargas", journal.summary().toArray(String[]::new));
            detail.button(16, Items.PAPER, GOLD, "Ficha no chat", () -> command(base), "Regras, limites e recursos");
            if (journal.entries().isEmpty()) detail.info(22, Items.MAP, GRAY, "Ainda sem registros");
            for (int i = 0; i < journal.entries().size(); i++) {
                String row = journal.entries().get(i);
                String id = row.split(" ", 2)[0];
                String label = "Diário · " + ((pageNumber - 1) * 7 + i + 1);
                if (track.id().equals("researcher") && track.status().equals("Piloto")
                        && net.minecraft.resources.ResourceLocation.tryParse(id) != null) {
                    detail.button(19 + i, Items.MAP, AQUA, label, () -> command(base + " rota " + id),
                            row, "Consultar rota de campo");
                } else detail.info(19 + i, Items.WRITABLE_BOOK, AQUA, label, row);
            }
            if (!track.status().equals("Desativada") && !track.id().equals("hunter"))
                detail.button(44, Items.BOOKSHELF, AQUA, "Caderno pessoal", () -> command(base + " caderno"),
                        "Consulte equipe, atlas ou desafios desta skill no chat.");
            if (track.id().equals("breeder") && !track.status().equals("Desativada"))
                detail.button(31, Items.SPYGLASS, AQUA, "Comparar IVs", () -> compareSlots(track, icon, lines, pageNumber, 0),
                        "Selecione dois parceiros da equipe.");
            if (track.status().equals("Piloto")) {
                switch (track.id()) {
                    case "hunter" -> detail.button(31, Items.REDSTONE, GREEN, "Ativar Pulso", () -> command(base + " pulso"), track.resource());
                    case "trainer", "bond", "evolutionist" -> {
                        var verb = switch (track.id()) {
                            case "bond" -> "dupla";
                            case "trainer" -> "acampar";
                            default -> "guia";
                        };
                        for (int i = 1; i <= 6; i++) {
                            int which = i;
                            detail.button(27 + i, Items.NAME_TAG, GREEN, verb + " · " + i,
                                    () -> command(base + " " + verb + " " + which), track.resource());
                        }
                    }
                }
            }
            if (track.status().equals("Piloto"))
                detail.button(43, Items.GOLD_INGOT, GOLD, "Classificação", () -> command(
                        (hasCommand("mctop") ? "mctop " : "skills top ") + track.id()));
            if (pageNumber > 1) detail.button(38, Items.ARROW, AQUA, "Anterior", () -> track(track, icon, lines, pageNumber - 1));
            if (journal.more()) detail.button(42, Items.ARROW, AQUA, "Próxima", () -> track(track, icon, lines, pageNumber + 1));
            detail.show();
        });
    }

    private void compareSlots(Track track, Item icon, List<String> lines, int number, int first) {
        var page = new Page(first == 0 ? "Primeiro parceiro" : "Comparar com o espaço " + first,
                () -> track(track, icon, lines, number));
        for (int slot = 1; slot <= 6; slot++) {
            int choice = slot;
            if (choice == first) page.info(9 + choice, Items.LIME_DYE, GREEN, "Selecionado · " + choice);
            else page.button(9 + choice, Items.NAME_TAG, AQUA, "Espaço " + choice, () -> {
                if (first == 0) compareSlots(track, icon, lines, number, choice);
                else command("skills pokemon breeder comparar " + first + " " + choice);
            });
        }
        page.show();
    }

    private final class Page {
        final String title;
        final CompoundTag data = new CompoundTag();
        final SimpleContainer grid = new SimpleContainer(45);
        final Map<Integer, Runnable> actions = new HashMap<>();
        ChestMenu menu;

        Page(String title, Runnable back) {
            this.title = title;
            for (int i = 36; i < 45; i++) info(i, Items.BLACK_STAINED_GLASS_PANE, GRAY, " ");
            if (back != null) {
                button(36, Items.ARROW, YELLOW, "Voltar", back);
                button(37, Items.COMPASS, AQUA, "Início", SkillsMenu.this::home);
            }
            if (hasCommand("bmphone")) button(39, Items.CLOCK, AQUA, "Celular", () -> command("bmphone"));
            button(40, Items.BARRIER, RED, "Fechar", player::closeContainer);
        }

        void button(int slot, Item icon, ChatFormatting color, String title, Runnable action, String... lines) {
            actions.put(slot, action);
            info(slot, icon, color, title, lines);
        }

        void info(int slot, Item icon, ChatFormatting color, String title, String... lines) {
            if (!title.isBlank()) data.putString("card" + slot, String.join("\n", lines));
            var item = new ItemStack(icon);
            item.remove(DataComponents.ATTRIBUTE_MODIFIERS);
            item.set(DataComponents.CUSTOM_NAME, label(title, color));
            List<Component> lore = new ArrayList<>();
            for (String line : lines) {
                if (line.startsWith("|") || line.startsWith("·")) {
                    int filled = (int) line.chars().filter(ch -> ch == '|').count();
                    lore.add(Component.literal("|".repeat(filled)).withStyle(AQUA)
                            .append(label("|".repeat(10 - filled), DARK_GRAY)).append(label(line.substring(10), AQUA)));
                    continue;
                }
                while (line.length() > 24) {
                    int cut = line.lastIndexOf(' ', 24);
                    if (cut < 1) cut = 24;
                    lore.add(label(line.substring(0, cut), WHITE));
                    line = line.substring(cut).stripLeading();
                }
                lore.add(label(line, line.contains("%") ? AQUA : WHITE));
            }
            if (actions.containsKey(slot)) lore.add(label("» Clique", YELLOW));
            item.set(DataComponents.LORE, new ItemLore(lore));
            grid.setItem(slot, item);
        }

        Component label(String text, ChatFormatting color) {
            return Component.literal(text).withStyle(s -> s.withColor(color).withItalic(false));
        }

        boolean current() {
            return menu != null && player.containerMenu == menu && !player.hasDisconnected()
                    && ClassicGate.access().admits(player.getUUID());
        }

        void show() {
            var type = presentation == null ? MenuType.GENERIC_9x5 : presentation.type();
            var provider = new SimpleMenuProvider((id, inventory, owner) ->
                    menu = new ChestMenu(type, id, inventory, grid, 5) {
                        @Override public void clicked(int slot, int button, ClickType type, Player who) {
                            if (who == player && current() && type == ClickType.PICKUP && button == 0 && getCarried().isEmpty()) {
                                var action = actions.get(slot);
                                if (action != null) action.run();
                            }
                            if (current()) sendAllDataToRemote();
                        }
                        @Override public ItemStack quickMoveStack(Player who, int slot) { return ItemStack.EMPTY; }
                        @Override public boolean canDragTo(Slot slot) { return false; }
                        @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) { return false; }
                    }, Component.literal(title));
            if (presentation == null) {
                player.openMenu(provider);
                return;
            }
            data.putString("page", "bigbangskills:panel");
            data.putInt("rows", 5);
            data.putLong("primary", actions.keySet().stream().mapToLong(i -> 1L << i).reduce(0L, (a,b) -> a | b));
            data.putInt("back", actions.containsKey(36) ? 36 : -1);
            data.putInt("close", 40);
            data.putInt("skills_schema", 1);
            player.openMenu(presentation.wrap().apply(provider, data));
        }
    }
}
