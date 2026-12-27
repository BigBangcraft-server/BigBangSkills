package com.bigbangcraft.bigbangskills.fabric;

import com.bigbangcraft.bigbangskills.platform.SkillScenarios;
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
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;

public final class SkillsGameTest extends SkillScenarios implements FabricGameTest {
    protected void click(ServerPlayer player, BlockHitResult hit) {
        UseBlockCallback.EVENT.invoker().interact(player, player.level(), MAIN_HAND, hit);
    }

    protected void use(ServerPlayer player) {
        UseItemCallback.EVENT.invoker().interact(player, player.level(), MAIN_HAND);
    }

    protected void fish(ServerPlayer player, FishingHook hook) {
        if (FabricBootstrap.acceptFishingCatch(hook)) FabricBootstrap.recordFishing(player, hook, new ItemStack(Items.COD));
    }

    protected void tame(ServerPlayer player, Animal animal) {
        if (animal instanceof TamableAnimal pet) pet.tame(player);
        else ((AbstractHorse) animal).tameWithName(player);
    }

    protected Class<?> bootstrap() { return FabricBootstrap.class; }
    protected void arrowOrigin(AbstractArrow arrow) { FabricBootstrap.recordArrowOrigin(arrow); }

    protected void brew(ServerPlayer player, BlockPos pos, NonNullList<ItemStack> items, boolean before) {
        if (before) {
            FabricBootstrap.recordBrewingOwner(pos, player.level(), player);
            FabricBootstrap.recordBrewingBefore(pos, player.level(), items);
        } else FabricBootstrap.recordBrewingAfter(pos, player.level(), items);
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
