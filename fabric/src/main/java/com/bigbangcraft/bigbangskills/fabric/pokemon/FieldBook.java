package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;

/** Personal progress from confirmed receipts. Never pass a live entity to the database worker. */
record FieldBook(int level, Map<String, Set<String>> atlas, List<String> pins, Set<String> paths,
                 String reference, Map<String, Partner> partners, List<String> fossils) {
    record Partner(int peak, int achievements, long last, int victories) {
        static final Partner EMPTY = new Partner(0, 0, 0, 0);
    }

    static FieldBook read(Connection db, UUID player, PokemonSkill skill, Instant now, List<String> team) throws SQLException {
        String id = player.toString();
        int xp = 0;
        var atlas = new TreeMap<String, Set<String>>();
        var paths = new TreeSet<String>();
        var pins = new ArrayList<String>();
        var partners = new HashMap<String, Partner>();
        String reference = "";
        try (var q = db.prepareStatement("""
                SELECT a.species,a.biome,d.fact,a.xp
                FROM pokemon_action a LEFT JOIN pokemon_detail d USING(root)
                WHERE a.player=? AND a.skill=? AND a.xp>0
                """)) {
            q.setString(1, id);
            q.setString(2, skill.id);
            try (var rows = q.executeQuery()) {
                while (rows.next()) {
                    xp += rows.getInt(4);
                    if (skill == PokemonSkill.RESEARCHER || skill == PokemonSkill.POKEANGLER)
                        atlas.computeIfAbsent(rows.getString(1), key -> new TreeSet<>()).add(rows.getString(2));
                    if (skill == PokemonSkill.EVOLUTIONIST && rows.getString(3) != null) paths.add(rows.getString(3));
                }
            }
        }
        if (skill == PokemonSkill.BOND) {
            try (var q = db.prepareStatement("""
                    SELECT coalesce((SELECT peak FROM pokemon_bond WHERE subject=?),0), count(*),max(stamp),
                      (SELECT count(DISTINCT a.species) FROM pokemon_action a JOIN pokemon_detail d USING(root)
                       WHERE a.player=? AND a.skill='trainer' AND a.xp>0 AND a.day=? AND d.partner=?)
                    FROM pokemon_action WHERE player=? AND skill='bond' AND xp>0 AND subject=?
                    """)) {
                for (String member : team) {
                    q.setString(1, member);
                    q.setString(2, id);
                    q.setString(3, now.atZone(PokemonLedger.ZONE).toLocalDate().toString());
                    q.setString(4, member);
                    q.setString(5, id);
                    q.setString(6, member);
                    try (var row = q.executeQuery()) {
                        if (row.next()) partners.put(member, new Partner(row.getInt(1), row.getInt(2), row.getLong(3), row.getInt(4)));
                    }
                }
            }
        }
        try (var q = db.prepareStatement("SELECT kind,value FROM pokemon_preference WHERE player=? ORDER BY value")) {
            q.setString(1, id);
            try (var rows = q.executeQuery()) {
                while (rows.next()) {
                    if (rows.getString(1).equals("pin")) pins.add(rows.getString(2));
                    else if (rows.getString(1).equals("ivs")) reference = rows.getString(2);
                }
            }
        }
        var fossils = new ArrayList<String>();
        if (skill == PokemonSkill.RESEARCHER) {
            try (var q = db.prepareStatement("SELECT species FROM pokemon_fossil WHERE player=? ORDER BY species")) {
                q.setString(1, id);
                try (var r = q.executeQuery()) {
                    while (r.next()) fossils.add(r.getString(1));
                }
            }
        }
        return new FieldBook(PokemonSkill.level(xp), atlas, pins, paths, reference, partners, fossils);
    }

    static String compare(String left, String right, int level, int selected) {
        if (selected != 0 && level < 15) return "Filtro de IVs disponível no nível 15.";
        String[] a = left.split("/"), b = right.split("/");
        if (a.length != 6 || b.length != 6) return "Selecione uma referência válida.";
        String[] labels = {"HP", "Ataque", "Defesa", "At. esp.", "Def. esp.", "Velocidade"};
        var results = new ArrayList<String>();
        for (int i = 0; i < 6; i++) {
            if (selected != 0 && selected != i + 1) continue;
            results.add((level >= 5 && !a[i].equals(b[i]) ? "◆ " : "") + labels[i] + " " + a[i] + "/" + b[i]);
        }
        return String.join(" · ", results);
    }
}
