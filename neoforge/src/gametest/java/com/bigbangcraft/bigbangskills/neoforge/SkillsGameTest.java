package com.bigbangcraft.bigbangskills.neoforge;

import com.bigbangcraft.bigbangskills.platform.SkillScenarios;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bigbangskills")
@PrefixGameTestTemplate(false)
public final class SkillsGameTest extends SkillScenarios {
    static {
        try {
            net.minecraft.gametest.framework.GlobalTestReporter.replaceWith(
                    new net.minecraft.gametest.framework.JUnitLikeTestReporter(new java.io.File("report.xml")));
        } catch (javax.xml.parsers.ParserConfigurationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final String EMPTY_STRUCTURE = "empty";

    protected void click(ServerPlayer player, BlockHitResult hit) {
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, MAIN_HAND, hit.getBlockPos(), hit));
    }

    protected void use(ServerPlayer player, net.minecraft.world.InteractionHand hand) {
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, hand));
    }

    protected void fish(ServerPlayer player, FishingHook hook) {
        NeoForge.EVENT_BUS.post(new ItemFishedEvent(List.of(new ItemStack(Items.COD)), 1, hook));
    }

    protected void tame(ServerPlayer player, Animal animal) {
        if (net.neoforged.neoforge.event.EventHooks.onAnimalTame(animal, player)) return;
        if (animal instanceof TamableAnimal pet) pet.tame(player);
        else ((AbstractHorse) animal).tameWithName(player);
    }

    protected Class<?> bootstrap() { return NeoForgeBootstrap.class; }
    protected void leftClick(ServerPlayer player, BlockPos pos) {
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.LeftClickBlock(player, pos, net.minecraft.core.Direction.UP,
                PlayerInteractEvent.LeftClickBlock.Action.START));
    }
    protected void inspectPet(ServerPlayer player, net.minecraft.world.entity.Entity pet) {
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.AttackEntityEvent(player, pet));
    }
    protected void ice(FishingHook hook) { NeoForgeBootstrap.iceFishing(hook); }
    protected boolean bounce(net.minecraft.world.entity.projectile.Arrow arrow, BlockHitResult hit) {
        return NeoForgeBootstrap.tryTrickShot(arrow, hit);
    }
    protected void arrowOrigin(AbstractArrow arrow) { NeoForgeBootstrap.recordArrowOrigin(arrow); }

    protected void brew(ServerPlayer player, BlockPos pos, NonNullList<ItemStack> items, boolean before) {
        if (before) {
            NeoForgeBootstrap.recordBrewingOwner(pos, player.level(), player);
            NeoForgeBootstrap.recordBrewingBefore(pos, player.level(), items);
        } else NeoForgeBootstrap.recordBrewingAfter(pos, player.level(), items);
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void messages(GameTestHelper h) { scenario_messages(h); }
    // Other scenarios use admin commands that invalidate the warm ranking cache.
    @GameTest(template = EMPTY_STRUCTURE, batch = "rankings", timeoutTicks = 400)
    public void rankings(GameTestHelper h) { scenario_rankings(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void gathering(GameTestHelper h) { scenario_gathering(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "gathering_tools", timeoutTicks = 400)
    public void gatheringTools(GameTestHelper h) { scenario_gatheringTools(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "gameplay_reload", timeoutTicks = 600)
    public void reloadGameplay(GameTestHelper h) { scenario_reloadGameplay(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void placedOre(GameTestHelper h) { scenario_placedOre(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "block_index", timeoutTicks = 600)
    public void blockIndex(GameTestHelper h) { scenario_blockIndex(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "cooldown_load", timeoutTicks = 2400)
    public void cooldownLoad(GameTestHelper h) {
        new com.bigbangcraft.bigbangskills.platform.CooldownScenario(h).start();
    }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400)
    public void blockRestart(GameTestHelper h) { scenario_blockRestart(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void blockTransfers(GameTestHelper h) { scenario_blockTransfers(h, false); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void stations(GameTestHelper h) { scenario_stations(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void taming(GameTestHelper h) { scenario_taming(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void salvageSwap(GameTestHelper h) { scenario_salvageSwap(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void melee(GameTestHelper h) { scenario_melee(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void combatAccounting(GameTestHelper h) { scenario_combatAccounting(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "prepared", timeoutTicks = 300)
    public void readyStrike(GameTestHelper h) { scenario_readyStrike(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "prepared", timeoutTicks = 300)
    public void miningSpeed(GameTestHelper h) { scenario_miningSpeed(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void fishingAndFalls(GameTestHelper h) { scenario_fishingAndFalls(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void teleport(GameTestHelper h) { scenario_teleport(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void projectiles(GameTestHelper h) { scenario_projectiles(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void fortune(GameTestHelper h) { scenario_fortune(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void fallRoute(GameTestHelper h) { scenario_fallRoute(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void mixedAxe(GameTestHelper h) { scenario_mixedAxe(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void closeRanking(GameTestHelper h) { scenario_closeRanking(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void arrowFlight(GameTestHelper h) { scenario_arrowFlight(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void sessionBoundary(GameTestHelper h) { scenario_sessionBoundary(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void seeds(GameTestHelper h) { scenario_seeds(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void pets(GameTestHelper h) { scenario_pets(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void terrain(GameTestHelper h) { scenario_terrain(h); }
    @GameTest(template = EMPTY_STRUCTURE, batch = "parity", timeoutTicks = 400)
    public void spears(GameTestHelper h) { scenario_spears(h); }

    // GameTestServer runs unpaced. The SQL retry waits one real second.
    @GameTest(template = EMPTY_STRUCTURE, batch = "recovery", timeoutTicks = 30000)
    public void splitRecovery(GameTestHelper h) { scenario_splitRecovery(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void repair(GameTestHelper h) { scenario_repair(h); }
}
