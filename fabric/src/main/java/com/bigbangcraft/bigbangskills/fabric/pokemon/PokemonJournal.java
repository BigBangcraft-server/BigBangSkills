package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Read on the ledger worker. Never expose another player's team, raw identifiers or positions. */
record PokemonJournal(List<String> summary, List<String> entries, boolean more) {
    static final int PAGE = 7;

    static PokemonJournal read(Connection c, UUID owner, PokemonSkill skill, int page, Instant now)
            throws SQLException {
        if (page < 1 || page > 100000) throw new IllegalArgumentException("Invalid page");
        String player = owner.toString();
        var local = now.atZone(PokemonLedger.ZONE);
        String day = local.toLocalDate().toString();
        List<String> summary = new ArrayList<>(), entries = new ArrayList<>();
        int level;
        try (var q = c.prepareStatement("""
                SELECT coalesce(sum(xp),0),coalesce(sum(CASE WHEN day=? THEN xp END),0),
                       count(DISTINCT species),min(CASE WHEN stamp>? THEN stamp END),
                       count(CASE WHEN stamp>? THEN 1 END)
                FROM pokemon_action WHERE player=? AND skill=? AND xp>0
                """)) {
            q.setString(1, day);
            q.setLong(2, now.minusSeconds(60).toEpochMilli());
            q.setLong(3, now.minusSeconds(60).toEpochMilli());
            q.setString(4, player);
            q.setString(5, skill.id);
            try (var row = q.executeQuery()) {
                row.next();
                level = PokemonSkill.level(row.getInt(1));
                summary.add("Hoje · " + row.getInt(2) + "/720 XP · " + row.getInt(3)
                        + (row.getInt(3) == 1 ? " espécie" : " espécies") + " no diário");
                if (level == 50) summary.add("★ Mestre · " + skill.label);
                else if (row.getInt(2) >= 720) summary.add("Próxima janela à meia-noite de Brasília");
                else if (row.getInt(5) >= 2)
                    summary.add("Próximo ganho em " + Math.ceilDiv(row.getLong(4) + 60000 - now.toEpochMilli(), 1000L) + " s");
            }
        }
        var effect = switch (skill) {
            case HUNTER -> PokemonLedger.Effect.PULSE;
            case TRAINER -> PokemonLedger.Effect.CAMP;
            case RESEARCHER -> PokemonLedger.Effect.ROUTE;
            default -> null;
        };
        if (effect != null) {
            try (var q = c.prepareStatement("SELECT max(stamp) FROM pokemon_effect WHERE player=? AND effect=?")) {
                q.setString(1, player);
                q.setString(2, effect.id);
                try (var row = q.executeQuery()) {
                    long when = row.next() ? row.getLong(1) : 0;
                    long remaining = Math.ceilDiv(when - now.toEpochMilli(), 1000L) + switch (effect) {
                        case CAMP -> 900;
                        case PULSE -> 480;
                        case ROUTE -> 300 - 4 * (level - 1);
                    };
                    if (when > 0 && remaining > 0) summary.add("Recurso em recarga por " + remaining + " s");
                }
            }
        }
        if (skill == PokemonSkill.POKEANGLER || skill == PokemonSkill.HUNTER || skill == PokemonSkill.RESEARCHER) {
            try (var q = c.prepareStatement("""
                    SELECT 1 FROM pokemon_action
                    WHERE player=? AND skill IN ('hunter','researcher','pokeangler') AND xp>0
                    GROUP BY subject HAVING count(DISTINCT skill)=3 LIMIT 1
                    """)) {
                q.setString(1, player);
                try (var result = q.executeQuery()) {
                    if (result.next()) summary.add("★ Jornada das águas · pesca, pesquisa e captura do mesmo Pokémon");
                }
            }
        }
        if (skill == PokemonSkill.EVOLUTIONIST || skill == PokemonSkill.BOND || skill == PokemonSkill.TRAINER) {
            try (var q = c.prepareStatement("""
                    SELECT 1 FROM pokemon_action a JOIN pokemon_detail d USING(root)
                    JOIN pokemon_action e ON e.subject=d.partner AND e.player=a.player
                    WHERE a.player=? AND a.skill='trainer' AND a.xp>0 AND e.skill='evolutionist'
                      AND e.xp>0 AND e.stamp<a.stamp LIMIT 1
                    """)) {
                q.setString(1, player);
                try (var result = q.executeQuery()) {
                    if (result.next()) summary.add("★ Dupla evoluída · vitória com o parceiro que você evoluiu");
                }
            }
        }
        if (skill == PokemonSkill.RESEARCHER) {
            var fossils = list(c, "SELECT species FROM pokemon_fossil WHERE player=? ORDER BY species", player);
            if (!fossils.isEmpty()) summary.add("Paleontologia · " + fossils.size()
                    + (fossils.size() == 1 ? " selo · " : " selos · ") +
                    String.join(", ", fossils.stream().limit(3).toList()));
        }
        if (skill == PokemonSkill.HUNTER || skill == PokemonSkill.BREEDER || skill == PokemonSkill.POKEANGLER
                || skill == PokemonSkill.TRAINER || skill == PokemonSkill.EVOLUTIONIST) {
            boolean battle = skill == PokemonSkill.TRAINER;
            boolean path = skill == PokemonSkill.EVOLUTIONIST;
            String key = path ? "d.fact" : "a.species";
            String sql = "SELECT " + key + ",sum(CASE WHEN a.xp>0 THEN 1 ELSE 0 END),min(CASE WHEN a.xp>0 THEN a.stamp END)"
                    + (path ? ",(SELECT count(*) FROM pokemon_action x JOIN pokemon_detail y USING(root)"
                            + " WHERE x.player=a.player AND x.skill='evolutionist' AND y.fact=d.fact AND x.xp>0)" : "")
                    + " FROM pokemon_action a LEFT JOIN pokemon_detail d USING(root)"
                    + " WHERE a.player=? AND a.skill=? AND " + (battle ? "a.stamp>?" : "a.day=?")
                    + " GROUP BY " + key + " ORDER BY max(a.stamp) DESC LIMIT 3";
            try (var q = c.prepareStatement(sql)) {
                q.setString(1, player);
                q.setString(2, skill.id);
                if (battle) q.setLong(3, now.minusSeconds(1800).toEpochMilli());
                else q.setString(3, day);
                try (var rows = q.executeQuery()) {
                    while (rows.next()) {
                        int n = rows.getInt(2);
                        int cap = skill == PokemonSkill.HUNTER || skill == PokemonSkill.POKEANGLER ? 5 : 3;
                        int base = switch (skill) {
                            case HUNTER -> n < 3 ? 12 : 6;
                            case POKEANGLER -> n < 3 ? 10 : 5;
                            case EVOLUTIONIST -> rows.getInt(4) == 0 ? 36 : 24;
                            default -> 10;
                        };
                        String next = n < cap ? "base +" + base : battle
                                ? "libera em " + Math.ceilDiv(rows.getLong(3) + 1800000 - now.toEpochMilli(), 1000L) + " s"
                                : "libera à meia-noite";
                        summary.add(rows.getString(1) + " · " + n + "/" + cap + " · " + next);
                    }
                }
            }
        }
        if (skill == PokemonSkill.HUNTER && level >= 5) {
            int best = 0, index = 0, start = 0;
            var last = new java.util.HashMap<String, Integer>();
            try (var q = c.prepareStatement("SELECT species FROM pokemon_action WHERE player=? AND skill='hunter' AND xp>0 ORDER BY stamp,root")) {
                q.setString(1, player);
                try (var r = q.executeQuery()) {
                    while (r.next()) {
                        var prev = last.put(r.getString(1), index);
                        if (prev != null) start = Math.max(start, prev + 1);
                        best = Math.max(best, ++index - start);
                    }
                }
            }
            summary.add("Recorde de espécies sem repetir · " + best);
        }
        if (skill == PokemonSkill.BREEDER && level >= 30) {
            var records = list(c, """
                    SELECT fact FROM pokemon_action JOIN pokemon_detail USING(root)
                    WHERE player=? AND skill='breeder' AND xp>0
                    """, player);
            int[] best = new int[6];
            for (String row : records) {
                String[] parts = row.split("/");
                if (parts.length == 6) for (int i = 0; i < 6; i++) {
                    if (parts[i].matches("[0-9]{1,2}")) best[i] = Math.max(best[i], Integer.parseInt(parts[i]));
                }
            }
            if (!records.isEmpty()) summary.add("Maiores IVs por atributo · " + java.util.Arrays.toString(best));
        }
        if (skill == PokemonSkill.TRAINER && level >= 30) {
            var partners = list(c, """
                    SELECT d.fact FROM pokemon_action a JOIN pokemon_detail d USING(root)
                    WHERE a.player=? AND a.skill='trainer' AND a.xp>0 AND d.fact<>'' ORDER BY a.stamp DESC
                    """, player);
            var counts = new java.util.HashMap<String, Integer>();
            for (String party : partners) for (String member : party.split(", ")) counts.merge(member, 1, Integer::sum);
            summary.add("Rotação · " + Math.min(3, counts.size()) + "/3 espécies participantes");
            if (level >= 50) counts.entrySet().stream().sorted(java.util.Map.Entry.<String,Integer>comparingByValue().reversed())
                    .limit(3).forEach(e -> summary.add(e.getKey() + " · " + e.getValue() + " lutas"));
        }
        String sql = """
                SELECT a.species,a.biome,a.xp,d.variant,d.fact
                FROM pokemon_action a LEFT JOIN pokemon_detail d USING(root)
                WHERE a.player=? AND a.skill=? AND a.xp>0
                ORDER BY a.stamp DESC,a.root LIMIT ? OFFSET ?
                """;
        try (var q = c.prepareStatement(sql)) {
            q.setString(1, player);
            q.setString(2, skill.id);
            q.setInt(3, PAGE + 1);
            q.setInt(4, (page - 1) * PAGE);
            try (var rows = q.executeQuery()) {
                while (rows.next()) {
                    String variant = rows.getString(4), fact = rows.getString(5);
                    String line = rows.getString(1) + " · +" + rows.getInt(3) + " XP";
                    if (variant != null && !variant.isBlank() && !variant.equalsIgnoreCase("normal")) line += " · " + variant;
                    if (!skill.expansion() && skill != PokemonSkill.BREEDER || skill == PokemonSkill.POKEANGLER)
                        line += " · " + rows.getString(2);
                    if (fact != null && !fact.isEmpty() && (level >= 5 || skill == PokemonSkill.EVOLUTIONIST || skill == PokemonSkill.BOND))
                        line += " · " + fact + (skill == PokemonSkill.BOND && !fact.equals("dupla") ? "%" : "");
                    entries.add(line);
                }
            }
        }
        boolean more = entries.size() > PAGE;
        if (more) entries.removeLast();
        return new PokemonJournal(List.copyOf(summary), List.copyOf(entries), more);
    }

    private static List<String> list(Connection c, String sql, String player) throws SQLException {
        var result = new ArrayList<String>();
        try (var q = c.prepareStatement(sql)) {
            q.setString(1, player);
            try (var rows = q.executeQuery()) {
                while (rows.next()) result.add(rows.getString(1));
            }
        }
        return result;
    }
}
