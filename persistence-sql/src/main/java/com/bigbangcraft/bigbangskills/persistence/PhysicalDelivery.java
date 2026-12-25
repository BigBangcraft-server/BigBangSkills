package com.bigbangcraft.bigbangskills.persistence;

import java.sql.*;
import java.util.*;
import javax.sql.DataSource;

/** Call from an IO worker. The provider must schedule item operations on the server thread. */
public final class PhysicalDelivery {
    public enum Outcome { DELIVERED, OFFLINE, FULL, UNKNOWN }
    public enum Prize { NONE_PROVEN, DELIVERED, UNKNOWN }
    public record Key(UUID serial, UUID owner, String keyId) {}
    public record Consumption(UUID openingId, Key actual, Prize prize) {}
    public interface Provider {
        // The same operation ID must never create a second copy. No world drops.
        Outcome giveOnce(UUID operation, Key key);
        // Return only signed, settled consumption records from the official opening journal.
        Optional<Consumption> consumed(UUID opening);
    }

    private final DataSource db;
    private final Provider provider;

    public PhysicalDelivery(DataSource db, Provider provider) {
        this.db = Objects.requireNonNull(db);
        this.provider = Objects.requireNonNull(provider);
    }

    public boolean dispatch(UUID serial) throws SQLException {
        Key key;
        UUID operation;
        String pending;
        // Reserve durably before calling foreign code. Interrupted delivery requires reconciliation.
        try (var c = db.getConnection()) {
            c.setAutoCommit(false);
            try (var reserve = c.prepareStatement("""
                    UPDATE skill_key_action SET decision='SENDING'
                    WHERE root_id=? AND mode_id='FIXED' AND decision IN ('PENDING','REFUND')
                    """)) {
                reserve.setString(1, serial.toString());
                if (reserve.executeUpdate() != 1) { c.rollback(); return false; }
            }
            try (var q = c.prepareStatement("SELECT owner,key_id,opening_id FROM skill_key_action WHERE root_id=?")) {
                q.setString(1, serial.toString());
                try (var r = q.executeQuery()) {
                    if (!r.next()) throw new SQLException("missing reserved key");
                    key = new Key(serial, UUID.fromString(r.getString(1)), r.getString(2));
                    if (!Set.of(KeyPolicy.IRON, KeyPolicy.COPPER).contains(key.keyId())) throw new SQLException("unknown physical key");
                    pending = r.getString(3) == null ? "PENDING" : "REFUND";
                    operation = r.getString(3) == null ? serial : UUID.fromString(r.getString(3));
                }
            }
            c.commit();
        }
        var result = provider.giveOnce(operation, key);
        String next = switch (result) {
            case DELIVERED -> "DELIVERED";
            case OFFLINE, FULL -> pending;
            case UNKNOWN -> "REVIEW";
        };
        try (var c = db.getConnection(); var q = c.prepareStatement(
                "UPDATE skill_key_action SET decision=? WHERE root_id=? AND decision='SENDING'")) {
            q.setString(1, next);
            q.setString(2, serial.toString());
            PhysicalKeyPilot.requireOne(q);
        }
        return result == Outcome.DELIVERED;
    }

    public boolean settle(UUID opening) throws SQLException {
        var receipt = provider.consumed(opening).orElse(null);
        if (receipt == null || !opening.equals(receipt.openingId())) return false;
        var key = receipt.actual();
        String next = switch (receipt.prize()) {
            case NONE_PROVEN -> "REFUND";
            case DELIVERED -> "USED";
            case UNKNOWN -> "REVIEW";
        };
        try (var c = db.getConnection()) {
            c.setAutoCommit(false);
            try (var q = c.prepareStatement("""
                    UPDATE skill_key_action SET decision=?,opening_id=?
                    WHERE root_id=? AND owner=? AND key_id=? AND mode_id='FIXED' AND decision='DELIVERED'
                    AND NOT EXISTS (SELECT 1 FROM skill_key_opening WHERE opening_id=?)
                    """)) {
                q.setString(1, next);
                q.setString(2, opening.toString());
                q.setString(3, key.serial().toString());
                q.setString(4, key.owner().toString());
                q.setString(5, key.keyId());
                q.setString(6, opening.toString());
                if (q.executeUpdate() != 1) { c.rollback(); return false; }
            }
            try (var q = c.prepareStatement("INSERT INTO skill_key_opening(opening_id,root_id,decision) VALUES(?,?,?)")) {
                q.setString(1, opening.toString());
                q.setString(2, key.serial().toString());
                q.setString(3, next);
                PhysicalKeyPilot.requireOne(q);
            }
            c.commit();
            return true;
        }
    }
}
