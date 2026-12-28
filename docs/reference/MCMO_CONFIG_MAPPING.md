# mcMMO configuration mapping

| mcMMO capability | BigBangSkills equivalent | Current status |
| --- | --- | --- |
| `Experience_Formula.Curve` | `experience.curve` in `skills.properties` | `LINEAR` validated at startup; unsupported curves fail closed |
| `Experience_Formula.Linear_Values.base/multiplier` | `experience.linear_base` / `experience.linear_multiplier` in `skills.properties` | 1020 / 20 defaults mapped, validated and consumed by the registry |
| `Experience_Formula.Exponential_Values.base/multiplier/exponent` | `experience.exponential_base` / `experience.exponential_multiplier` / `experience.exponential_exponent` | 2000 / 0.1 / 1.80 defaults mapped, validated and consumed when `experience.curve=EXPONENTIAL` |
| `Experience_Formula.Cumulative_Curve` | no equivalent | Not enabled by the fixed baseline; rejected rather than silently applying a per-skill approximation |
| `Skills.Acrobatics.Prevent_Dodge_Lightning` | `acrobatics.prevent_dodge_lightning` | default `0`; both loaders skip Dodge against lightning when set to `1` |
| `Experience_Values.Acrobatics.FeatherFall_Multiplier` | `actions-xp.properties` `acrobatics|featherfall_multiplier` | default `2.0`; applied when Feather Falling is present on boots in both loaders |
| Existing `skills.properties` files | schema-preserving fallback/migration | Missing progression/activation/Alchemy hopper/Fishing keys are rewritten as schema 6 while existing skill settings are retained |
| Existing `formulas.properties` files | default-preserving formula migration | Missing validated formula keys are written on load while existing numeric overrides and salvage block are retained |
| `Experience_Formula.Multiplier.Global` | `experience.global_xp_multiplier` | validated central modifier, default `1` |
| `Experience_Formula.Multiplier.PVP` | `experience.pvp_xp_multiplier` | validated central PvP modifier, default `1` |
| `Experience_Values.PVP.Rewards` | `experience.pvp_rewards` | validated central PvP award gate, default `true` |
| `Experience_Values.PVP.BaseXP` | `combat.pvp_base_xp` | validated shared combat XP base, default `20` |
| `ExploitFix.Combat.XPCeiling.Enabled/Damage_Limit` | `combat.xp_ceiling_enabled` / `combat.xp_damage_ceiling` | baseline enabled with damage ceiling `100`; combat XP uses effective damage times base XP |
| `Experience_Formula.Skill_Multiplier.*` | per-skill XP modifier | `skills.properties` `skill.<path>.xp_multiplier` |
| `Experience_Values.<Skill>.<Material>` | namespaced XP table keyed by registry ID/tag | block/action tables externalized; Excavation/Herbalism block path active |
| `Treasures.yml` / `Hylian_Luck` | per-source bonus item, XP, chance and level | Excavation and Herbalism tables are external at `skills/excavation-treasures.properties` and `skills/herbalism-treasures.properties`, with fixed baseline defaults |
| `Skills.<Skill>.Level_Cap` | `SkillDefinition.maxLevel` | validated `skills.properties` `level_cap`; `0` means no limit |
| `Skills.<Skill>.Enabled_For_PVP/PVE` | event-context policy | validated gates in common award dispatcher |
| `Abilities.Enabled` | `skill.<skill>.abilities_enabled` | gates active ability activation; passive effects remain enabled, matching mcMMO's activation-only setting |
| `Abilities.Activation.Only_Activate_When_Sneaking` | `abilities.only_activate_when_sneaking` | default `false`; both loaders reject right-click active-ability activation while standing when enabled |
| `Abilities.Tools.Durability_Loss` | `abilities.durability_loss` in `formulas.properties` | default `1`; `0` disables the extra active-ability tool damage on both loaders |
| `Abilities.Cooldowns.*` | `CooldownService` + `skill.<skill>.ability_cooldown_seconds` | server activation and `/skills <skill>` display use catalog defaults (Blast Mining 60s; other active abilities 240s); a non-default skill value overrides |
| Skill detail metadata | common `SkillMessageFormatter` | `/skills <skill>` dynamically shows XP curve parameters, passive/active modes and ranks, activation syntax, cooldowns, enabled/PvP/PvE/ability restrictions and per-skill XP multiplier |
| Explicit cooldown equal to a catalog default | `skill.<skill>.ability_cooldown_override_seconds` | optional override removes the `240` sentinel ambiguity; e.g. Mining `240` explicitly changes Blast Mining to 240s |
| `Abilities.Max_Seconds.*` | `AbilityDefinition.duration` | zero default uses configurable formula `2 + min(abilities.duration_cap_level, level) / abilities.duration_increase_level`; explicit duration overrides |
| `Skills.General.Ability.Length.Standard.CapLevel/IncreaseLevel` | `abilities.duration_cap_level` / `abilities.duration_increase_level` | defaults `50` / `5`, validated and consumed by both loaders |
| `Rank.*` / `SubSkillType` unlocks | `DefaultAbilityCatalog` loaded from baseline-derived resource | rank-1 metadata mapped for all 81 subskills |
| `Diminished_Returns.*` | central anti-exploit rate policy | `diminished-returns.properties`; disabled by default and applied before XP persistence |
| `Skills.General.LimitBreak.AllowPVE` | global Limit Break target restriction | `formulas.properties` `combat.limit_break_allow_pve`; default disabled |
| mcMMO secondary combat target checks | `CombatSkillEngine.secondaryTargetAllowed` plus loader entity ownership/PvP checks | AOE skips own tamed pets/horses, spectators and players outside enabled PvP; party, region, NPC and vanish integration remains pending |
| `Bonus_Drops.*` | configured drop modifiers | Mining/Woodcutting/Herbalism Double Drops and Verdant Bounty are level/formula driven; Mining and Woodcutting defaults/overrides live in `skills/mining-drops.properties` and `skills/woodcutting-drops.properties`; Blast Mining bonus drops are configurable with rank multiplier/chance |
| `ExploitFix.TreeFellerReducedXP` | `woodcutting.tree_feller_reduced_xp` | validated boolean-like formula; default `1` preserves the mcMMO default |
| `Fishing` treasure files | `fishing-treasures.properties` plus `fishing-shake.properties` | Baseline reward entries are generated externally; namespaced item IDs, amount, XP, rarity and enchantability are validated |
| `Fishing_ExploitFix_Options` | `SkillFormulaConfig` + `FishingEngine` stationary/rapid catch guard | defaults 3 blocks / 10 catches; external values validated and active; `food.<namespace>:<item>` action entries opt modded food into Fisherman's Diet |
| `Skills.Fishing.ShakeChance` / `VanillaXPMultiplier` | `FishingEngine` rank tables | common table and vanilla reward mutation active; configurable Shake loot mutation active |
| `Skills.Fishing.MasterAngler` | `fishing.master_angler_*` formula keys | per-rank/boat/Lure reductions and minimum wait caps are validated and applied by both loader mixins |
| `Skills.Fishing.Drops_Enabled` | `fishing.drops_enabled` | default `true`; gates custom Treasure Hunter rewards while vanilla fishing remains available |
| `Skills.Fishing.Override_Vanilla_Treasures` | `fishing.override_vanilla_treasures` | default `true`; non-fish vanilla loot is replaced with salmon before the catch item is spawned/evented |
| `Skills.Fishing.Extra_Fish` | `fishing.extra_fish` | default `false`; custom treasure replaces the vanilla catch, or preserves it and adds the treasure when enabled |
| `Skills.Fishing.Lure_Modifier` | `fishing.lure_modifier` | default `4.0`; Luck of the Sea scales custom treasure rolls by the configured percentage |
| `Skills.Fishing.Allow_Conflicting_Enchants` | `fishing.allow_conflicting_enchants` | default `false`; Magic Hunter refuses incompatible existing enchantments unless enabled |
| `Skills.Taming.Gore/FastFood/ThickFur/ShockProof/SharpenedClaws` | `SkillFormulaConfig` | defaults and external validation active |
| `Skills.Maces.Cripple.Chance_To_Apply_On_Hit.Rank_1..4` | `combat.maces.cripple_chance_rank_1..4` plus `combat.maces.cripple_max_percent` | baseline `10/15/20/33` is externalized and capped centrally |
| `Skills.Smelting.VanillaXPMultiplier.Rank_1..8` | `smelting.vanilla_xp_multiplier_rank_1..8` | baseline `1,2,3,3,4,4,5,5` is externalized and consumed by both loader XP hooks |
| `Skills.Axes.SkullSplitter.DamageModifier` | `combat.axes.skull_splitter_damage_divisor` | baseline divisor `2.0` is externalized and consumed by the common combat path |
| `Skills.Swords.Rupture.Duration_In_Seconds` | `combat.swords.rupture_duration_ticks_pvp/pve` | baseline 5 seconds / 100 ticks for players and mobs is externalized and validated |
| `Skills.Swords.Rupture.Chance_To_Apply_On_Hit` | `combat.swords.rupture_max_percent` plus `combat.swords.rupture_chance_rank_1..4` | baseline rank chances `15/33/40/66` are centrally capped and externally configurable |
| `Skills.Spears.Momentum.Chance_To_Apply_On_Hit.Rank_1..10` | `combat.spears.momentum_chance_rank_1..10` plus `combat.spears.momentum_max_percent` | baseline `5,10,15,20,25,30,35,40,45,50` is externalized and centrally capped |
| `Skills.Swords.SerratedStrikes.DamageModifier` | `combat.swords.serrated_strikes_damage_divisor` | baseline divisor `4.0` is externalized and consumed by the common combat path |
| `Skills.Acrobatics.XP_After_Teleport_Cooldown` | `acrobatics.xp_after_teleport_cooldown_seconds` | default `5`; teleport cooldown suppresses Acrobatics fall/roll XP in both loaders |
| Combat chance `MaxBonusLevel` values (Daze, Critical Strikes, Gore, Arrow Deflect, Iron Grip, Counter Attack) | corresponding `combat.*_max_level` keys | baseline `100` limits are externalized and validated |
| `Skills.Taming.CallOfTheWild` | `taming-summons.properties` | namespaced entity/item recipes, owner limit and lifespan; vanilla wolf/cat/horse defaults generated |
| `Skills.Taming.CallOfTheWild.MinHorseJumpStrength/MaxHorseJumpStrength` | `taming.call_of_wild_min_horse_jump_strength` / `taming.call_of_wild_max_horse_jump_strength` | baseline `0.7/2.0` is validated and applied to summoned horses by both loaders |
| `ExploitFix.COTWBreeding` | summoned animal breeding guard | `taming.cotw_breeding_prevented=1` marks Call of the Wild entities and blocks offspring creation in both loaders |
| `Skills.Alchemy.Concoctions` | `alchemy-concoctions.properties` | namespaced ingredient rank and optional registry-backed effect; vanilla effect fallback retained |
| `Skills.Alchemy.Enabled_for_Hoppers` | `alchemy.enabled_for_hoppers` | default `true`; hopper-marked brew cycles now gate Catalysis, Concoctions and Alchemy XP in both loaders while vanilla brewing remains available |
| `Skills.Alchemy.Prevent_Hopper_Transfer_Ingredients` | `alchemy.prevent_hopper_transfer_ingredients` | default `false`; both loader mixins can cancel ingredient insertion into Brewing Stands |
| `Skills.Alchemy.Prevent_Hopper_Transfer_Bottles` | `alchemy.prevent_hopper_transfer_bottles` | default `false`; both loader mixins can cancel potion/splash/lingering bottle insertion into Brewing Stands |
| `Skills.Mining.BlastMining.Bonus_Drops` | `mining.blast_bonus_drops_*` | enabled by default; rank multiplier and 50% bonus chance match baseline |
| `Skills.Mining.BlastMining.BlastRadiusModifier` / `OreBonus` / `BlastDamageDecrease` | `mining.blast_radius_bonus_rank_*` / `mining.blast_ore_bonus_rank_*` / `mining.blast_damage_reduction_rank_*` | all eight baseline ranks and base radius are externalized and validated |
| `Skills.Mining.BlastMining.RemoteDetonationDistance` | `mining.blast_remote_detonation_distance` | validated integer distance in blocks; default `100` |
| `Skills.Mining.Detonator_Name` | `mining.detonator_item` | default `minecraft:flint_and_steel`; remote Blast Mining accepts the configured item or a pickaxe |
| `Skills.Woodcutting.CleanCuts/HarvestLumber.MaxBonusLevel` | `woodcutting.clean_cuts_max_level` / `woodcutting.harvest_lumber_max_level` | defaults `1000` / `100`, validated and consumed by the common drop path |
| `Skills.Herbalism.DoubleDrops.MaxBonusLevel` | `herbalism.double_drops_max_level` | default `100`, validated and consumed by the common drop path |
| `Skills.Herbalism.GreenThumb/HylianLuck/ShroomThumb.MaxBonusLevel` | `herbalism.green_thumb_max_level` / `herbalism.hylian_luck_max_level` / `herbalism.shroom_thumb_max_level` | baseline `100` limits are externalized and consumed by both loaders |
| `Skills.Herbalism.Prevent_AFK_Leveling` | `herbalism.prevent_afk_leveling` | default `true`; mounted-player Herbalism XP, Hylian Luck and Green Thumb processing are blocked |
| `Green_Thumb_Replanting_Crops.<crop>` | `herbalism.replant_<crop>` | defaults enabled for wheat, carrots, potatoes, beetroots, nether wart, cocoa and sweet berry bush; loaders consume the per-crop gate |
| `Skills.Woodcutting.Tree_Feller_Sounds` | `woodcutting.tree_feller_sounds` | default `true`; Tree Feller plays the activation sound when enabled |
| `Skills.Repair.SuperRepair.MaxBonusLevel` | `repair.super_repair_max_level` | baseline `100` limit is externalized and consumed by the common repair path |
| `Experience_Values.Combat.Multiplier.<entity>` | namespaced combat entity XP action | `actions-xp.properties` accepts `multiplier.<namespace>:<entity>` with vanilla path fallback |
| `Experience_Formula.Player_Tamed.Multiplier` | tamed-target combat XP | `combat.tamed_mob_xp_multiplier=0` by default; common resolver applies it to tameable animals and horses |
| `Experience_Formula.Mobspawners/ Eggs/ Nether_Portal/ Breeding.Multiplier` | spawn-origin combat XP | `combat.spawner_mob_xp_multiplier=0` / `combat.egg_mob_xp_multiplier=0` / `combat.nether_portal_mob_xp_multiplier=0` / `combat.bred_mob_xp_multiplier=1`; origins are persisted as entity tags by both loaders |
| Modded combat weapon classification | `combat-weapons.properties` | Direct hits and ability preparation use the explicit item mapping first, then spear ID detection, then the vanilla item class. Projectile origin is tracked separately. |
| `Experience_Values.Archery.Distance_Multiplier` | projectile distance XP bonus | `formulas.properties` `combat.archery.distance_xp_multiplier=0.025`, capped at 50 blocks from tracked arrow origin |
| `Skills.Archery.ForceMultiplier` | projectile launch force XP bonus | `combat.archery.force_multiplier=2.0`, normalized from initial arrow velocity and capped at `1.0` |
| `Repair.Anvil_Material` | `repair.anvil_block` | default `minecraft:iron_block`; the configured station is consumed by the loader interaction |
| `Repair.Confirm_Required` | `repair.confirmation_required` | default `1`; second click within 3 seconds is required for station repair |
| `Repair.Use_Enchanted_Materials` | `repair.use_enchanted_materials` | default `0`; custom Repair station consumes only unenchanted material unless enabled |
| `Skills.Repair.Anvil_Messages` / `Anvil_Placed_Sounds` / `Anvil_Use_Sounds` | `repair.messages_enabled` / `repair.placed_sounds_enabled` / `repair.use_sounds_enabled` | default `1`; confirmation/failure messages, configured station placement and successful station sounds are configurable |
| `Skills.Salvage.Anvil_Messages` / `Anvil_Placed_Sounds` / `Anvil_Use_Sounds` | `salvage.messages_enabled` / `salvage.placed_sounds_enabled` / `salvage.use_sounds_enabled` | default `1`; confirmation/failure messages, configured station placement and successful salvage sounds are configurable |
| Repair/Salvage material maps | namespaced item/material rules | `salvage.properties` and generated `repair.properties`; legacy `item=category` remains valid, while `item=category|minimum_quantity|xp_multiplier` overrides modded Repair values; vanilla defaults follow baseline family rules |
| `Salvage.ArcaneSalvage` loss/downgrade/max level | `SkillFormulaConfig` | `salvage.arcane_salvage_*` validated and used by extraction |
| `Skills.Unarmed.Disarm.ChanceMax/MaxBonusLevel` | disarm chance cap | `combat.unarmed.disarm_max_percent=33` / `combat.unarmed.disarm_max_level=100`, both validated and consumed by the common resolver |
| `Skills.Unarmed.Disarm.AntiTheft` | protected disarm item pickup | `combat.unarmed.disarm_anti_theft=0` by default; protected drops carry the original owner's server-side tag |
| `Skills.Unarmed.SteelArmStyle.Damage_Override/Override.Rank_*` | `combat.unarmed.steel_arm_damage_override` / `combat.unarmed.steel_arm_override_rank_*` | default override disabled; all 20 baseline values are externalized and validated |
| `Skills.Unarmed.Block_Cracker.Allow_Block_Cracker` | `combat.unarmed.block_cracker_enabled` | default `true`; loader interaction is explicitly gated |
| `Skills.Unarmed.Items_As_Unarmed` | `combat.unarmed.items_as_unarmed` | default `false`; unknown held items can opt into Unarmed classification |

All future mappings must use registry IDs, tags or validated config keys. No skill listener may embed material XP values.
