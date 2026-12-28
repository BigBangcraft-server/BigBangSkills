package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.config.ResearchCoverage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ResearchCoverageTest {
 @TempDir Path dir;
 @Test void newerGymVersionsRetainPortAndConquestRequirements() {
  assertTrue(ResearchCoverage.supported("bigbanggyms","0.5.7"));
  assertTrue(ResearchCoverage.supported("bigbanggyms","0.5.8"));
  assertFalse(ResearchCoverage.supported("bigbanggyms","0.5.3"));
  assertFalse(ResearchCoverage.supported("bigbanggyms","unknown"));
  assertTrue(ResearchCoverage.supported("bigbangessentials","1.0.2.6+build.1700"));
  assertTrue(ResearchCoverage.supported("bigminecraftaddons","0.8.23+caixa.1"));
  assertFalse(ResearchCoverage.supported("bigminecraftaddons","0.8.9"));
 }
 @Test void exactInitializedProvidersOnly() {
  var started=Map.of("bigbangsafari","0.1.2","bigbanggyms","0.5.4","bigbangdungeon","1.7.4+pesca.1",
    "bigminecraftaddons","0.8.17+porto.3","bigbangessentials","1.0.2.6+build.1625");
  for(var entry:started.entrySet()) assertTrue(ResearchCoverage.covers(entry.getKey(),entry.getValue(),started));
  assertFalse(ResearchCoverage.covers("bigbangsafari","0.1.3",started));
  assertFalse(ResearchCoverage.covers("bigbangsafari","0.1.2",Map.of()));
  assertFalse(ResearchCoverage.covers("bigbangcobbleevents","0.1.0",started));
  assertFalse(ResearchCoverage.covers("bigbangsafari",null,started));
  var permitted = new ActivityProbe.Result("safari", ActivityProbe.State.CLEAR, "gate");
  var unknown = new ActivityProbe.Result("world_events", ActivityProbe.State.UNKNOWN, "sem contrato");
  assertTrue(ActivityProbe.allows(List.of(permitted)));
  assertFalse(ActivityProbe.allows(List.of(permitted,unknown)));
 }
 @Test void researchContextCannotEnableOtherExperimentalEffects() throws Exception {
  Path cfg=dir.resolve("pokemon.properties");
  Files.writeString(cfg,"mode=active\nhunter=true\nexperimental-capture=true\npulso=true\n"
      +"trainer-credit=true\nfield-route=true\nacampamento=true\ncompare-ivs=true\nclues=true\n");
  var c=PokemonConfig.load(cfg,false,true,false);
  assertTrue(c.activeContext());
  assertFalse(c.hunter());assertFalse(c.pulse());assertFalse(c.trainerCredit());
  assertFalse(c.fieldRoute());assertFalse(c.camp());assertFalse(c.compareIvs());assertFalse(c.clues());
  assertTrue(c.researcher());
 }
}
