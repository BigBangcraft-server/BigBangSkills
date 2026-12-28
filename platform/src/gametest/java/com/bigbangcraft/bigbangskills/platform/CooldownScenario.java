package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.AbilityDefinition;
import com.bigbangcraft.bigbangskills.common.ability.AbilityService;
import com.bigbangcraft.bigbangskills.common.ability.AbilityType;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.zip.CRC32C;
import net.minecraft.gametest.framework.GameTestHelper;

/** Exercise real durable activation on the game thread, isolated from the world's deadlines. */
public final class CooldownScenario {
    private static final int[] POPULATIONS = {10, 500, 1500};
    private static final int[] BURSTS = {1, 5, 20};
    private static final int PERIOD = 105;
    private static final Instant NOW = Instant.parse("2026-12-27T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final AbilityDefinition ACTIVE = new AbilityDefinition("mining.super_breaker",
            SkillId.parseUserInput("mining"), AbilityType.ACTIVE, 50, Duration.ofSeconds(240), Duration.ofSeconds(3));
    private final GameTestHelper h;
    private final StringBuilder csv = new StringBuilder("seed,burst,sample,tick_ns,activation_ns\n");

    public CooldownScenario(GameTestHelper h) { this.h = h; }

    public void start() {
        if (!Files.exists(Path.of("measure-cooldowns"))) {
            h.succeed();
            return;
        }
        step(0);
    }

    // Each tick starts from the same population. Prepare the independent files on the previous tick.
    private void step(int i) {
        try {
            if (i == POPULATIONS.length * BURSTS.length * PERIOD) {
                Files.writeString(Path.of("cooldowns.csv"), csv);
                h.succeed();
                return;
            }
            int population = POPULATIONS[i / PERIOD / BURSTS.length];
            int burst = BURSTS[i / PERIOD % BURSTS.length];
            var path = Path.of("cooldowns-bench.dat");
            seed(path, population);
            var abilities = AbilityService.persistent(CLOCK, path);
            h.runAfterDelay(1, () -> sample(i, population, burst, path, abilities));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void sample(int i, int population, int burst, Path path, AbilityService abilities) {
        var server = h.getLevel().getServer();
        int tick = server.getTickCount();
        long start = System.nanoTime();
        for (int j = 0; j < burst; j++) {
            var id = new UUID(1, j);
            h.assertTrue(abilities.activate(id, ACTIVE, 50, NOW) && abilities.isActive(id, ACTIVE.id(), NOW),
                    "Activation denied");
        }
        long elapsed = System.nanoTime() - start;
        h.runAfterDelay(1, () -> {
            var times = server.getTickTimesNanos();
            long tickTime = times[Math.floorMod(tick, times.length)];
            h.assertTrue(server.getTickCount() == tick + 1 && tickTime >= elapsed, "Invalid cooldown sample");
            var reopened = AbilityService.persistent(CLOCK, path);
            h.assertTrue(reopened.available() && reopened.secondsLeft(new UUID(0, population - 1), ACTIVE.id()) == 240,
                    "Old deadline lost");
            for (int j = 0; j < burst; j++) {
                h.assertTrue(reopened.secondsLeft(new UUID(1, j), ACTIVE.id()) == 240, "New deadline lost");
            }
            if (i % PERIOD >= 5) csv.append(population).append(',').append(burst).append(',').append(i % PERIOD - 4)
                    .append(',').append(tickTime).append(',').append(elapsed).append('\n');
            step(i + 1);
        });
    }

    private static void seed(Path path, int population) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var data = new DataOutputStream(bytes)) {
            data.writeInt(0x42424331);
            for (int j = 0; j < population; j++) {
                data.writeLong(0);
                data.writeLong(j);
                data.writeUTF(ACTIVE.id());
                data.writeLong(NOW.getEpochSecond() + 240);
                data.writeInt(0);
            }
            var crc = new CRC32C();
            crc.update(bytes.toByteArray());
            data.writeInt((int) crc.getValue());
        }
        Files.write(path, bytes.toByteArray());
    }
}
