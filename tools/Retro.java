import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.CooldownService;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.progression.RetroPreview;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Offline. Read reconciled, anonymized balances or export an old-format cooldown file to a new path. */
public final class Retro {
    public static void main(String[] args) throws Exception {
        if (args.length == 3 && args[0].equals("cooldowns")) {
            CooldownService.exportLegacy(Path.of(args[1]), Path.of(args[2]), Instant.now());
            return;
        }
        if (args.length != 3 || !args[0].equals("preview"))
            throw new IllegalArgumentException("preview skills.properties balances.tsv | cooldowns journal new-file");
        var dir = Files.createTempDirectory("retro-preview-");
        var copy = dir.resolve("skills.properties");
        SkillConfig config;
        try {
            Files.copy(Path.of(args[1]),copy);
            config = SkillConfig.loadOrCreate(copy);
        } finally {
            Files.deleteIfExists(copy);
            Files.delete(dir);
        }
        if (config.linearBase()!=1020 || config.linearMultiplier()!=20)
            System.err.println("Curva personalizada. Os marcos de referência mudam.");
        Map<String,Map<SkillId,BigDecimal>> profiles = new TreeMap<>();
        try (var reader = Files.newBufferedReader(Path.of(args[2]))) {
            String line;
            while ((line=reader.readLine())!=null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                var values = line.split("\\t",-1);
                if (values.length!=4 || values[0].isBlank() || values[1].isBlank()) throw new IllegalArgumentException("Invalid balance row");
                var id = SkillId.parseUserInput(values[2]);
                var xp = new BigDecimal(values[3]);
                if (xp.signum()<0 || !config.rules().containsKey(id)) throw new IllegalArgumentException("Invalid balance or skill");
                var balances = profiles.computeIfAbsent(values[0]+"\t"+values[1],ignored -> new HashMap<>());
                if (balances.putIfAbsent(id,xp)!=null) throw new IllegalArgumentException("Repeated balance");
            }
        }
        System.out.println("scope\tprofile\tskill\txp\tstandard\tretro\tprogress\tpower_old\tpower_new\tcap\tlost_rank_and_recovery_xp");
        for (var entry: profiles.entrySet()) {
            var preview = RetroPreview.project(config,entry.getValue());
            for (var r : preview.rows())
                System.out.printf("%s\t%s\t%s\t%d\t%d\t%s\t%d\t%d\t%d\t%s%n",entry.getKey(),r.skill().path(),
                        r.xp().toPlainString(),r.standard(),r.retro(),r.progress().toPlainString(),preview.standardPower(),
                        preview.retroPower(),r.configuredCap(),r.lostRanks());
        }
    }
}
