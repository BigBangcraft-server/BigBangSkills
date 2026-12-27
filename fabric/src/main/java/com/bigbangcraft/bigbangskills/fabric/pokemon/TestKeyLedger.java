package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/** No redemption API. Every mark references the original verified action in its own SQL transaction. */
final class TestKeyLedger {
    private static final String POLICY = "field-7-v1";
    record Balance(int teste1, int teste2, int marks) {}
    static final Balance EMPTY = new Balance(0, 0, 0);

    static void initialize(Statement s) throws SQLException {
        s.execute("""
                CREATE TABLE IF NOT EXISTS pokemon_test_event(
                  seq INTEGER PRIMARY KEY, root TEXT UNIQUE NOT NULL REFERENCES pokemon_action(root),
                  policy TEXT NOT NULL, decision TEXT NOT NULL,
                  key_id TEXT CHECK(key_id IN ('teste1','teste2')),
                  CHECK(key_id IS NULL OR decision='MARK')
                )
                """);
        s.execute("CREATE INDEX IF NOT EXISTS pokemon_test_owner ON pokemon_action(player,root)");
    }

    private record State(long lastMinute, int marks, int keys, int second, int today, int weekly) {}

    private static State state(Connection c, UUID player, String day, String week) throws SQLException {
        try (var s = c.prepareStatement("""
                SELECT COALESCE(MAX(a.stamp / 60000),-1), count(*), count(t.key_id),
                       count(CASE WHEN t.key_id='teste2' THEN 1 END),
                       count(CASE WHEN a.day=? THEN t.key_id END),
                       count(CASE WHEN a.week=? THEN t.key_id END)
                FROM pokemon_action a JOIN pokemon_test_event t USING(root)
                WHERE a.player=? AND t.policy=? AND t.decision='MARK'
                """)) {
            s.setString(1, day);
            s.setString(2, week);
            s.setString(3, player.toString());
            s.setString(4, POLICY);
            try (var r = s.executeQuery()) {
                if (!r.next()) throw new SQLException("Missing pilot state");
                return new State(r.getLong(1),r.getInt(2),r.getInt(3),r.getInt(4),r.getInt(5),r.getInt(6));
            }
        }
    }

    static Balance balance(Connection c, UUID player) throws SQLException {
        var old = state(c, player, "", "");
        return new Balance(old.keys() - old.second(), old.second(), old.marks() % 7);
    }

    private static boolean canonical(PokemonLedger.Action action) {
        String root = action.root();
        if (action.skill() == PokemonSkill.RESEARCHER)
            return root.equals("scan/" + action.player() + "/" + action.subject());
        if (action.skill() != PokemonSkill.TRAINER) return false;
        var parts = root.split("/", -1);
        if (parts.length != 3 || !parts[0].equals("battle") || !parts[2].equals(action.player().toString())) return false;
        try { return UUID.fromString(parts[1]).toString().equals(parts[1]); }
        catch (IllegalArgumentException bad) { return false; }
    }

    // Called only inside BEGIN IMMEDIATE. Replay/conflict have already returned without touching this journal.
    record Credit(int marks, String key) {}

    static Credit record(Connection c, PokemonLedger.Action action, int xp, String day, String week) throws SQLException {
        if (action.skill() != PokemonSkill.RESEARCHER && action.skill() != PokemonSkill.TRAINER) return null;
        Credit credit = null;
        String reason;
        String key = null;
        if (!canonical(action)) reason = "INVALID_ROOT";
        else if (xp <= 0) reason = "NO_XP";
        else {
            var old = state(c, action.player(), day, week);
            long minute = action.time().toEpochMilli() / 60000;
            if (minute < old.lastMinute()) reason = "LATE";
            else if (minute == old.lastMinute()) reason = "SAME_MINUTE";
            else if (old.today() >= 18) reason = "DAILY";
            else if (old.weekly() >= 126) reason = "WEEKLY";
            else {
                reason = "MARK";
                if ((old.marks() + 1) % 7 == 0) key = (old.keys() + 1) % 4 == 0 ? "teste2" : "teste1";
                credit = new Credit((old.marks() + 1) % 7, key);
            }
        }
        try (var insert = c.prepareStatement("INSERT INTO pokemon_test_event(root,policy,decision,key_id) VALUES(?,?,?,?)")) {
            insert.setString(1, action.root());
            insert.setString(2, POLICY);
            insert.setString(3, reason);
            insert.setString(4, key);
            if (insert.executeUpdate() != 1) throw new SQLException("Expected one pilot decision");
        }
        return credit;
    }
}
