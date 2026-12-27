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

    protected void use(ServerPlayer player) {
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, MAIN_HAND));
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
    protected void arrowOrigin(AbstractArrow arrow) { NeoForgeBootstrap.recordArrowOrigin(arrow); }

    protected void brew(ServerPlayer player, BlockPos pos, NonNullList<ItemStack> items, boolean before) {
        if (before) {
            NeoForgeBootstrap.recordBrewingOwner(pos, player.level(), player);
            NeoForgeBootstrap.recordBrewingBefore(pos, player.level(), items);
        } else NeoForgeBootstrap.recordBrewingAfter(pos, player.level(), items);
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void messages(GameTestHelper h) { scenario_messages(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400)
    public void rankings(GameTestHelper h) { scenario_rankings(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void gathering(GameTestHelper h) { scenario_gathering(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void placedOre(GameTestHelper h) { scenario_placedOre(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void stations(GameTestHelper h) { scenario_stations(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void taming(GameTestHelper h) { scenario_taming(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void salvageSwap(GameTestHelper h) { scenario_salvageSwap(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void melee(GameTestHelper h) { scenario_melee(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void fishingAndFalls(GameTestHelper h) { scenario_fishingAndFalls(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void teleport(GameTestHelper h) { scenario_teleport(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void projectiles(GameTestHelper h) { scenario_projectiles(h); }
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 240)
    public void repair(GameTestHelper h) { scenario_repair(h); }
}
