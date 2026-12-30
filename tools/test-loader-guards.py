#!/usr/bin/env python3
"""Structural checks only. Does not simulate event dispatch, cancellation or item spawning."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
failed = []

def read(name):
    return next(root.glob("*/src/main/java/**/" + name + ".java")).read_text()

def check(label, ok):
    print("PASS" if ok else "FAIL", label)
    if not ok:
        failed.append(label)

def ordered(body, *tokens):
    for token in tokens:
        before, found, body = body.partition(token)
        if not found:
            return False
    return True

check("secondary breaks are opt-in for lab use only", ordered(read("SkillConfig"),
      "boolean chainsEnabled()", 'Boolean.getBoolean("bigbangskills.testing.allowUnprotectedChains")'))
neo = read("NeoForgeBootstrap")
before = neo.split("private void onBlockBreak(")[1].split("private void onBlockDrops(")[0]
drops = neo.split("private void onBlockDrops(")[1].split("\n    }")[0]
check("no early XP or mark deletion", "progress.blockBreak(" not in before and "tracker.clear(" not in before)
check("match actor, position, state, survival and accepted result",
      ordered(drops, "breakAttempts.remove(new BreakAttempt(player.getUUID(), key))",
              "attempt.state() != event.getState()", "FakePlayer", "progress.blockBreak(", "!result.accepted()) return;",
              "addExcavationTreasures(", "replantHerbalism("))
check("expire attempts at tick end", ordered(neo, "void onServerTick(", "breakAttempts.clear()"))
check("quarantine secondary breaks", ordered(neo, "private void chainBreak(", "SkillConfig.chainsEnabled()", ".destroyBlock("))
check("defer combat effects", "applyCombatEffect(" not in neo.split("void onDamagePost(")[0]
      and ordered(neo, "void onDamagePost(", "!result.accepted()", "applyCombatEffect("))
fabric = read("FabricBootstrap")
check("Fabric uses vanilla drops once without rerolling Fortune", ordered(fabric, "dropBonuses.get(",
      "bonus.world() != world", "!bonus.pos().equals(pos)", "bonus.state() != state", "dropBonuses.remove(",
      "original.isEmpty()", "new java.util.ArrayList<>(original)", "drops.add(item.copy())")
      and ordered(read("BlockDropsMixin"), "dropResources(", "getDrops(", "FabricBootstrap.bonusDrops(")
      and "Block.getDrops(" not in fabric.split("PlayerBlockBreakEvents.AFTER.register")[1].split("PlayerBlockBreakEvents.CANCELED")[0])
check("Fabric retires unconsumed drop bonuses", "FabricBootstrap.finishDrops(" in next(
      root.glob("fabric/src/main/java/**/MiningStartMixin.java")).read_text() and "dropBonuses.clear()" in fabric)
for name, code, tick in [("Fabric", fabric, "END_SERVER_TICK.register"), ("NeoForge", neo, "void onServerTick(")]:
    check(name + " combat lifetime", ordered(code, tick, "PENDING_COMBAT.remove()"))
    check(name + " confirmed blast removal", ordered(code, "boolean processBlastExplosion(", "if (!level.setBlock(", "if (placed", "xp = xp.add("))
    check(name + " TNT damage only", ordered(code, "blastMiningOwner(net.minecraft.world.damagesource.DamageSource source)", "return blastMiningOwner(source.getDirectEntity());") and "if (source instanceof ServerPlayer player) return player;" not in code.split("blastMiningOwner(net.minecraft.world.entity.Entity source) {")[1].split("}")[0])
    check(name + " disarm hand", "combatEffects.applyCombatEffect(" in code and ordered(read("CombatEffects"), "victim.drop(", "drop != null && victim.getMainHandItem() == held", "victim.setItemSlot("))
    check(name + " salvage switch", ordered(code, 'rule(SkillId.parse("bigbangskills:salvage")).enabled()', 'salvage.resolve('))
    check(name + " reset outcome", ordered(code, "private int adminReset(", "progress.adminReset(", "summary.accepted()"))
check("NeoForge gate fishing orb", ordered(neo, "void onFished(", "acceptCatch(", "eligibleFishing.add(hook.getUUID())", "modifyFishingXp(", "!instance.eligibleFishing.contains(hook.getUUID())"))
hook = next(root.glob("fabric/src/main/java/**/FishingHookMixin.java")).read_text()
check("gate fishing item, orb and XP together",
      ordered(hook, "bigbangskills$eligible ?", "modifyFishingXp(", "acceptFishingCatch(", "bigbangskills$eligible ?",
              "prepareFishingCatch(", "bigbangskills$eligible &&", "recordFishing(serverPlayer", "bigbangskills$eligible = false;"))
check("Fabric lethal receipt", ordered(fabric, "AFTER_DAMAGE.register", "blocked ? 0 : damageTaken, false",
      "AFTER_DEATH.register", "processCombatXp(entity, source, 0, true)", "recordArrowRetrieval(entity, source)",
      "pending.receipt().settle(", "ArrowOrigin.claim(", "progress.award(", "if (result.accepted())",
      "combatEffects.applyCombatEffect("))
check("lethal target only permits authorized area damage", ordered(read("CombatEffects"),
      "void applyCombatEffect(", "ClassicGate.allows(attacker, target)", "if (effect.aoeDamage() > 0",
      "ClassicGate.allows(attacker, entity)", "secondaryTargetAllowed(", "entity.hurt(",
      "if (!target.isAlive()) return;", "if (effect.daze())"))
for name, code in [("Fabric", fabric), ("NeoForge", neo)]:
    check(name + " disconnect on server", ordered(code, "server.execute(() -> {", "!server.isSameThread()",
          "current != null && current != leaving", "notifications.clear(id)", "progress.unload(id)"))
    check(name + " rejected break has no effects", ordered(code, "progress.blockBreak(action)",
          "notifications.profileWarning(", "!result.accepted()) return;", "var effect = result.blockEffect();"))
    check(name + " persistence wired", ordered(code, "AbilityService.persistent(", "bigbangskills-cooldowns.dat",
          "progress.enableRecovery(", "progress.start(repository::initializeAsync)"))
    check(name + " shared gate", ordered(code, "ClassicGate.start(", "progress.setGameplayGate(",
          "progress.start(repository::initializeAsync)", "ClassicGate.stop("))
    directory = root / name.lower() / "src/main"
    hook = next(directory.glob("java/**/PlayerAttackMixin.java")).read_text()
    config = next(directory.glob("resources/*mixins.json")).read_text()
    check(name + " sample original strength and wrap primary only",
          '"PlayerAttackMixin"' in config and ordered(hook, "getAttackStrengthScale(F)F", 'Share("strength")',
          "sample.set(strength)", "return strength;", "WrapOperation", "entity/Entity;hurt(", 'Share("strength")',
          "try (var hit = new DirectAttack(player, target, source, sample.get()))", "original.call(target, source, damage)"))
    check(name + " deny synthetic hits and sweep before offensive effects", ordered(code,
          "DirectAttack.claim(", "ClassicGate.damage(", "CombatEffects.secondaryDamage()",
          "getDirectEntity() == attacker && hit == null", "new CombatAction(",
          "hit == null ? attacker.getAttackStrengthScale(0.5F) : hit.strength()", "combat.resolve("))
    check(name + " receipt cannot outlive direct hit", ordered(code,
          "value.hit() == null || value.hit().current()", "ClassicGate.damage(", "pending.receipt().settle("))
    check(name + " deny before combat calculation", ordered(code,
          "float modifyIncomingDamage(" if name == "Fabric" else "void onIncomingDamage(",
          "ClassicGate.damage(", "resolveDodge(", "combat.resolve(", "PENDING_COMBAT.get().addLast("))
    check(name + " combat authorization renewed before XP", ordered(code,
          "void processCombatXp(" if name == "Fabric" else "void onDamagePost(",
          "ClassicGate.damage(", "pending.receipt().settle(", "progress.award(", "applyCombatEffect("))
    check(name + " placement preserved and drops gated", ordered(code, "!attempt.authorized() || !ClassicGate.allows(",
          "progress.blockBreak(action)", "!result.accepted()) return;", "result.blockEffect()"))
    check(name + " area and delayed damage", ordered(read("CombatEffects"), "void applyCombatEffect(", "ClassicGate.allows(attacker, target)",
          "ClassicGate.allows(attacker, entity)", "void tickRuptures(", "ClassicGate.allows(rupture.attacker, rupture.target)",
          "rupture.target.hurt(") and "combatEffects.tickRuptures()" in code
          and "ClassicGate.allows(pet.owner, pet.entity)" in code)
    check(name + " blast preflight", ordered(code, "boolean processBlastExplosion(", "ClassicGate.allows(player, tnt)",
          "ClassicGate.area(level, pos)", "level.setBlock("))
    check(name + " no protected activation", ordered(code, "int activateAbility(", "preparation.activateAbility(")
          and ordered(read("AbilityActivation"), "int activateAbility(", "ClassicGate.allows(player)", "config.available(",
                      "abilities.secondsLeft(", "ready.put(", "private static int confirm(", "abilities.activate(")
          and ordered(read("AbilityActivation"), "boolean begin(", "!prep.matches(player)", "ClassicGate.allows(player)",
                      "config.rule(skill).allowsCombat(pvp)", "config.available(", "state.level()", "return confirm(")
          and ordered(code, "preparation.tick(", "abilities.clearWhere("))
    check(name + " station and meal checks", code.count("ClassicGate.station(") == 4
          and "menu.bigbangskills$getAccess().evaluate(" in code and ordered(code, "void recordFood(",
          "ClassicGate.allows(player)", "getFoodData("))
    check(name + " fishing modifiers", ordered(code, "int modifyFishingXp(", "ClassicGate.allows(player, hook)",
          "int[] fishingWaitReduction(", "ClassicGate.allows(player, hook)", "void iceFishing(",
          "ClassicGate.area(level, neighbor)", "level.setBlock(neighbor"))
    check(name + " Port gate for direct transformations", ordered(code, "void iceFishing(",
          "ClassicGate.hasBuildingAccess(player)", "level.setBlock(neighbor")
          and ordered(code, "boolean blockCracker(", "ClassicGate.hasBuildingAccess(player)", "world.setBlock(pos, cracked"))
    check(name + " confirmed summons use the real stack", ordered(code, "boolean callOfWild(",
          "if (!world.addFreshEntity(pet))", "held.shrink(recipe.itemCount())", "summonedPets.put("))
plants = read("HerbalismActions")
check("both conversions and replant verify area and licence before debiting", ordered(plants,
      "int allowedLevel(", "ClassicGate.allows(player, world, pos)", "ClassicGate.hasBuildingAccess(player)",
      "void replantHerbalism(", "allowedLevel(player", "world.setBlock(", "stack.shrink(",
      "boolean convert(", "allowedLevel(player", "world.setBlock(", "held.shrink(", "other.shrink("))
pokemon = read("Cobblemon184")
check("optional adapter disabled before linkage or storage", ordered(read("PokemonExtension"),
      "if (loaded.mode() == PokemonConfig.Mode.OFF) return;", "Class.forName(ADAPTER)", "new PokemonLedger("))
check("guard all capture subscriptions", ordered(pokemon, "if (config.hunter()) {",
      "THROWN_POKEBALL_HIT", "if (config.pulse())", "POKEMON_CATCH_RATE", "POKEMON_CAPTURED",
      "BATTLE_STARTED_POST") and pokemon.count("POKEMON_CAPTURED") == 1)
check("unknown cannot authorize a field effect", ordered(pokemon, "boolean activityAllows(",
      "config.activeContext() && !watching(player)", "config.pack() || ClassicGate.allows(player)", "ActivityProbe.allows(")
      and ordered(read("ActivityContexts"), "if (pack)", "ClassicGate.allows(player)", "ClassicGate.allowsWildParticipant(player, wild)",
                  "eventActive(player.getUUID())", "hasActiveSession", "battle != wild", "rctBattle(wild)"))
check("covered parent does not certify unknown nested mod", "parent.isPresent() ? minimalMod(parent.orElseThrow()) : minimalMod(mod)" in read("PokemonExtension"))
check("research uses verified initialized classic provider", ordered(read("ActivityContexts"),
      "ClassicGate.researchProvider(id, version)", "ClassicGate.allows(player) ? ActivityProbe.State.CLEAR : UNKNOWN",
      'new ActivityProbe.Result(id, UNKNOWN, "complemento sem cobertura")'))
check("session bound and spectator veto", ordered(pokemon, "spectators.started(battle)", "spectators.ended(battle)",
      "player != proof.session()", "!disabled && config.activeContext()", "!watching(player)", "PokemonBattle::getSpectators"))
check("pending activity invalidation", ordered(pokemon, "void tick()", "battles.entrySet().removeIf(",
      "pulses.values().removeIf(", "captures.values().removeIf(", "campOffers.values().removeIf("))
check("pilot filters login and skills commands", ordered(fabric, "ClassicGate.access().admits(handler.getPlayer().getUUID())",
      'Commands.literal("skills")', "ClassicGate.access().admits(p.getUUID())"))
check("pilot requires genuine protected target checks", ordered(pokemon, "void scan(", "ClassicGate.allows(player, entity)",
      "void battleStart(", "eligible(player, PokemonSkill.TRAINER, battle)", "ClassicGate.allows(opponent.getEntity())", "opponent.getEntity().level() != player.level()", "void battle(",
      "eligible(player, PokemonSkill.TRAINER, battle)", "ClassicGate.allows(proof.target())", "player.level() != proof.target().level()", "if (!eligible(player, skill, wild)) return;", "ledger.submitReceipt("))
check("live Port licence before charging and during speed", ordered(read("AbilityActivation"),
      "void startBreaking(", "ClassicGate.hasBuildingAccess(player)", "begin(player, skill", "speed.addTransientModifier(",
      "void tick(", "ClassicGate.hasBuildingAccess(p)", "int activateAbility(", "ClassicGate.hasBuildingAccess(player)", "ready.put("))
check("Gyms 0.5.6 conquest and Port are separate checks", ordered(read("ClassicGate"),
      'needsPort = ResearchCoverage.atLeast(gymVersion, "0.5.6")',
      'needsPort ? playerCheck("com.bigbangcraft.gyms.Port", "restricted"', 'ResearchCoverage.atLeast(gymVersion, "0.5.5")',
      "boolean hasBuildingAccess(", "Level.OVERWORLD", "portRestricted.invoke(", "return false;"))
raise SystemExit(1 if failed else 0)
