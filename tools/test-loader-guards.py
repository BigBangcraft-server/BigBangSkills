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

neo = read("NeoForgeBootstrap")
before = neo.split("private void onBlockBreak(")[1].split("private void onBlockDrops(")[0]
drops = neo.split("private void onBlockDrops(")[1].split("\n    }")[0]
check("no early XP or mark deletion", "progress.blockBreak(" not in before and "tracker.clear(" not in before)
check("match actor, position, state, survival and accepted result",
      ordered(drops, "breakAttempts.remove(new BreakAttempt(player.getUUID(), key))",
              "attempt.state() != event.getState()", "FakePlayer", "progress.blockBreak(", "!result.accepted()) return;",
              "addExcavationTreasures(", "replantHerbalism("))
check("expire attempts at tick end", ordered(neo, "void onServerTick(", "breakAttempts.clear()"))
check("quarantine secondary breaks", ordered(neo, "private void chainBreak(", "allowUnprotectedChains", ".destroyBlock("))
check("defer combat effects", "applyCombatEffect(" not in neo.split("void onDamagePost(")[0]
      and ordered(neo, "void onDamagePost(", "!result.accepted()", "applyCombatEffect("))
fabric = read("FabricBootstrap")
for name, code, tick in [("Fabric", fabric, "END_SERVER_TICK.register"), ("NeoForge", neo, "void onServerTick(")]:
    check(name + " combat lifetime", ordered(code, tick, "PENDING_COMBAT.remove()"))
    check(name + " confirmed blast removal", ordered(code, "boolean processBlastExplosion(", "if (!level.setBlock(", "if (placed", "xp = xp.add("))
    check(name + " TNT damage only", ordered(code, "blastMiningOwner(net.minecraft.world.damagesource.DamageSource source)", "return blastMiningOwner(source.getDirectEntity());") and "if (source instanceof ServerPlayer player) return player;" not in code.split("blastMiningOwner(net.minecraft.world.entity.Entity source) {")[1].split("}")[0])
    check(name + " disarm hand", ordered(code, "victim.drop(", "drop != null && victim.getMainHandItem() == held", "victim.setItemSlot("))
    check(name + " salvage switch", ordered(code, 'rule(SkillId.parse("bigbangskills:salvage")).enabled()', 'salvage.resolve('))
    check(name + " reset outcome", ordered(code, "private int adminReset(", "progress.adminReset(", "summary.accepted()"))
check("NeoForge gate fishing orb", ordered(neo, "void onFished(", "acceptCatch(", "eligibleFishing.add(hook.getUUID())", "modifyFishingXp(", "!instance.eligibleFishing.contains(hook.getUUID())"))
hook = next(root.glob("fabric/src/main/java/**/FishingHookMixin.java")).read_text()
check("gate fishing item, orb and XP together",
      ordered(hook, "bigbangskills$eligible ?", "modifyFishingXp(", "acceptFishingCatch(", "bigbangskills$eligible ?",
              "prepareFishingCatch(", "bigbangskills$eligible &&", "recordFishing(serverPlayer", "bigbangskills$eligible = false;"))
check("Fabric lethal receipt", ordered(fabric, "AFTER_DAMAGE.register", "blocked ? 0 : damageTaken, false",
      "AFTER_DEATH.register", "processCombatXp(entity, source, 0, true)", "recordArrowRetrieval(entity, source)",
      "pending.receipt().settle(", "if (!died && target.isAlive()) applyCombatEffect("))
for name, code in [("Fabric", fabric), ("NeoForge", neo)]:
    check(name + " disconnect on server", ordered(code, "server.execute(() -> {", "!server.isSameThread()",
          "current != null && current != leaving", "notifications.clear(id)", "progress.unload(id)"))
    check(name + " rejected break has no effects", ordered(code, "progress.blockBreak(action)",
          "notifications.profileWarning(", "!result.accepted()) return;", "var effect = result.blockEffect();"))
    check(name + " persistence wired", ordered(code, "AbilityService.persistent(", "bigbangskills-cooldowns.dat",
          "progress.enableRecovery(", "progress.start(repository::initializeAsync)"))
pokemon = read("Cobblemon184")
check("optional adapter disabled before linkage or storage", ordered(read("PokemonExtension"),
      "if (loaded.mode() == PokemonConfig.Mode.OFF) return;", "Class.forName(ADAPTER)", "new PokemonLedger("))
check("guard all capture subscriptions", ordered(pokemon, "if (config.hunter()) {",
      "THROWN_POKEBALL_HIT", "if (config.pulse())", "POKEMON_CATCH_RATE", "POKEMON_CAPTURED",
      "BATTLE_STARTED_POST") and pokemon.count("POKEMON_CAPTURED") == 1)
check("unknown cannot authorize a field effect", ordered(pokemon, "boolean activityAllows(",
      "config.activeContext() && !watching(player)", "ActivityProbe.allows("))
check("session bound and spectator veto", ordered(pokemon, "spectators.started(battle)", "spectators.ended(battle)",
      "player != proof.session()", "!disabled && config.activeContext()", "!watching(player)", "PokemonBattle::getSpectators"))
check("pending activity invalidation", ordered(pokemon, "void tick()", "battles.values().removeIf(",
      "pulses.values().removeIf(", "captures.values().removeIf(", "campOffers.values().removeIf("))
raise SystemExit(1 if failed else 0)
