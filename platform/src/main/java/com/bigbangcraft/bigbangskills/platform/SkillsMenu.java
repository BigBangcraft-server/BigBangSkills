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
                         Consumer<Consumer<List<Track>>> pokemon) {
    public record Track(String id, String label, String status, int level, int xp, int floor, Integer next) {}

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
            player.sendSystemMessage(SkillChat.line("Perfil carregando. Tente /skills novamente.", YELLOW));
            return 0;
        }
        home();
        return 1;
    }

    private void home() {
        var profile = service.progress(player.getUUID()).orElse(null);
        if (profile == null) { player.closeContainer(); return; }
        var page = new Page("Habilidades clássicas · Beta", null);
        long power = PowerLevelCalculator.power(profile, registry);
        page.button(2, Items.NETHER_STAR, GOLD, "Poder geral · " + power, () -> ranking(null, Items.NETHER_STAR, 1),
                "Classificação geral", "Soma dos níveis das principais habilitadas.", "/skills top");
        page.info(4, Items.BOOK, GOLD, "Guia", "Clique para ver detalhes.", "/skills status", "/skills rank", "/skills ajuda");
        if (pokemon != null) page.button(6, Items.ENDER_EYE, LIGHT_PURPLE, "Cobblemon · Beta", this::tracks, "Ver as quatro trilhas");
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
        var state = service.progress(player.getUUID()).map(p -> p.get(skill.id())).orElse(null);
        if (state == null) { home(); return; }
        int level = state.level();
        var page = new Page(name(skill.nameKey()) + " · Beta", this::home);
        var rule = config.rule(skill.id());
        page.info(4, icon, AQUA, "Nível " + level, overview(skill, state, a -> config.available(a, formulas)).toArray(String[]::new));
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
            boolean paused = !config.available(a, formulas) || active && !abilities.available()
                    || reduction == 0 || roll.orElse(1) <= 0;
            var lore = new ArrayList<String>();
            lore.add(paused ? "Desativada" : rank == 0 ? "Bloqueada" : running ? "Em uso"
                    : active && preparation.prepared(player, a) ? "Em preparo"
                    : remaining > 0 ? "Em recarga · " + remaining + " s" : active ? "Ativável" : "Passiva liberada");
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
                () -> ranking(skill, icon, 1), "Posições por XP", "/skills top " + skill.id().path());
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
            var page = new Page("Cobblemon · Beta", this::home);
            if (rows.isEmpty()) page.info(22, Items.GRAY_DYE, GRAY, "Indisponível", "Sem dados do Cobblemon.");
            for (int i = 0; i < rows.size(); i++) {
                var track = rows.get(i);
                var icon = switch (track.id()) {
                    case "hunter" -> Items.COMPASS;
                    case "breeder" -> Items.EGG;
                    case "trainer" -> Items.TARGET;
                    default -> Items.SPYGLASS;
                };
                page.button(19 + 2 * i, icon, LIGHT_PURPLE, track.label(), () -> {
                    var detail = new Page(track.label(), this::tracks);
                    detail.info(22, icon, LIGHT_PURPLE, track.status(), progress(BigDecimal.valueOf(track.xp()),
                            BigDecimal.valueOf(track.floor()), track.next() == null ? null : BigDecimal.valueOf(track.next())).toArray(String[]::new));
                    detail.info(13, Items.BOOK, AQUA, "Nível " + track.level() + "/50", "Consulta no chat", "/skills pokemon " + track.id());
                    detail.show();
                }, track.status(), "Nível " + track.level() + " · " + track.xp() + " XP");
            }
            page.show();
        });
    }

    private final class Page {
        final String title;
        final SimpleContainer grid = new SimpleContainer(45);
        final Map<Integer, Runnable> actions = new HashMap<>();
        ChestMenu menu;

        Page(String title, Runnable back) {
            this.title = title;
            for (int i = 36; i < 45; i++) info(i, Items.BLACK_STAINED_GLASS_PANE, GRAY, " ");
            if (back != null) button(36, Items.ARROW, YELLOW, "Voltar", back);
            button(40, Items.BARRIER, RED, "Fechar", player::closeContainer);
        }

        void button(int slot, Item icon, ChatFormatting color, String title, Runnable action, String... lines) {
            actions.put(slot, action);
            info(slot, icon, color, title, lines);
        }

        void info(int slot, Item icon, ChatFormatting color, String title, String... lines) {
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
            player.openMenu(new SimpleMenuProvider((id, inventory, owner) ->
                    menu = new ChestMenu(MenuType.GENERIC_9x5, id, inventory, grid, 5) {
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
                    }, Component.literal(title)));
        }
    }
}
