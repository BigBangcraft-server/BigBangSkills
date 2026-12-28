package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** Paid and capped rows, all four tracks. Identical receipts are required in every variant. */
public final class LedgerProbe {
    private static final UUID OWNER = new UUID(1,1);
    private static final Instant NOW = Instant.parse("2026-12-27T15:00:00Z");

    public static void main(String[] args) throws Exception {
        if (Arrays.equals(args, new String[]{"--migration"})) {
            System.out.println("history,owners,sample,bytes_before,bytes_after,create_us,reopen_us");
            for (int count : new int[]{1000,50000}) for (int players : new int[]{1,101})
                measure(count,players,-1);
            return;
        }
        System.out.println("history,owners,index,bytes,insert_ms,recent_us,day_us,total_us,tx_p50_us,tx_p95_us");
        for (int count : new int[]{1000,50000}) for (int players : new int[]{1,101}) {
            var expected = measure(count,players,0);
            for (int kind : new int[]{1,2,3})
                if (!measure(count,players,kind).equals(expected)) throw new AssertionError("Decision drift");
        }
    }

    static List<PokemonLedger.Receipt> measure(int count,int players,int kind) throws Exception {
        Path file = Files.createTempFile("ledger-", ".db");
        var receipts = new ArrayList<PokemonLedger.Receipt>();
        try (var ledger = new PokemonLedger(file, Set.of(OWNER), true);
             var c = DriverManager.getConnection("jdbc:sqlite:"+file);
             var s = c.createStatement()) {
            ledger.submit(new PokemonLedger.Action("seed", PokemonSkill.TRAINER, new UUID(0,0),
                    new UUID(0,0),"seed","seed",NOW)).join();
            s.execute("DROP INDEX IF EXISTS pokemon_recent");
            s.execute("DROP INDEX IF EXISTS pokemon_balance");
            if (kind == 3) s.execute("CREATE INDEX pokemon_recent ON pokemon_action(player,skill,stamp,xp) WHERE xp>0");
            else if (kind >= 1) s.execute("CREATE INDEX pokemon_recent ON pokemon_action(player,skill,stamp) WHERE xp>0");
            if (kind == 2) s.execute("CREATE INDEX pokemon_balance ON pokemon_action(player,skill,day,xp)");
            long t = System.nanoTime();
            s.execute("BEGIN IMMEDIATE");
            try (var p = c.prepareStatement("INSERT INTO pokemon_action VALUES(?,?,?,?,?,?,?,?,?,?)")) {
                for (int i=0;i<count;i++) {
                    p.setString(1,"seed-"+i);
                    p.setString(2,new UUID(1,1+i%players).toString());
                    p.setString(3,PokemonSkill.values()[i%4].id);
                    p.setString(4,new UUID(0,i).toString());
                    p.setString(5,"species"+i%83);
                    p.setString(6,"biome"+i%11);
                    p.setString(7,"day"+(i/400));
                    p.setString(8,"week"+(i/2800));
                    p.setLong(9,NOW.minusSeconds(61L*(count-i)).toEpochMilli());
                    p.setInt(10,i%7 == 0 ? 10 : 0);
                    p.addBatch();
                    if (i%500==499) p.executeBatch();
                }
            }
            s.execute("COMMIT");
            long inserted = (System.nanoTime()-t)/1_000_000;
            if (kind == -1) {
                migration(file,s,count,players);
                return receipts;
            }
            long size = Files.size(file);
            String match = " FROM pokemon_action WHERE player='"+OWNER+"' AND skill='hunter'";
            long recent = time(s,"SELECT count(*)"+match+" AND stamp>"+NOW.minusSeconds(60).toEpochMilli()+" AND xp>0");
            long daily = time(s,"SELECT sum(xp)"+match+" AND day='day1'");
            long total = time(s,"SELECT sum(xp)"+match+" AND xp>0");
            long[] samples = new long[40];
            for (int i=0;i<samples.length;i++) {
                var action = new PokemonLedger.Action("new-"+i,PokemonSkill.values()[i%4],OWNER,
                        new UUID(2,i),"fresh"+i,"plains",NOW.plusSeconds(i*20L));
                t = System.nanoTime();
                var receipt = ledger.submitReceipt(action,0).join();
                samples[i]=(System.nanoTime()-t)/1000;
                receipts.add(receipt);
                if (ledger.submit(action).join()!=PokemonLedger.Result.REPLAY) throw new AssertionError("Duplicate");
            }
            Arrays.sort(samples);
            System.out.printf("%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",count,players,kind,size,inserted,
                    recent,daily,total,samples[19],samples[37]);
            return receipts;
        } finally { Files.delete(file); }
    }

    // The input is the isolated history seeded above, never a user-supplied database.
    static void migration(Path file, Statement s, int count, int players) throws Exception {
        String create = "CREATE INDEX IF NOT EXISTS pokemon_recent ON pokemon_action(player,skill,stamp,xp) WHERE xp>0";
        var before = balances(s);
        for (int sample = 1; sample <= 20; sample++) {
            s.execute("DROP INDEX IF EXISTS pokemon_recent");
            s.execute("VACUUM");
            long size = Files.size(file);
            long start = System.nanoTime();
            s.execute(create);
            long createUs = (System.nanoTime()-start)/1000;
            long after = Files.size(file);
            long reopenUs;
            try (var other = DriverManager.getConnection("jdbc:sqlite:"+file);
                 var query = other.createStatement()) {
                start = System.nanoTime();
                query.execute(create);
                reopenUs = (System.nanoTime()-start)/1000;
                if (!balances(query).equals(before)) throw new AssertionError("Balance drift");
                try (var result = query.executeQuery("PRAGMA quick_check")) {
                    if (!result.next() || !"ok".equals(result.getString(1))) throw new AssertionError("SQLite check");
                }
            }
            System.out.printf("%d,%d,%d,%d,%d,%d,%d%n",count,players,sample,size,after,createUs,reopenUs);
        }
    }

    static List<String> balances(Statement s) throws SQLException {
        var totals = new ArrayList<String>();
        try (var r = s.executeQuery("SELECT player,skill,count(*),sum(xp),sum(xp=0) FROM pokemon_action "
                + "GROUP BY player,skill ORDER BY player,skill")) {
            while (r.next()) totals.add(r.getString(1)+"/"+r.getString(2)+"/"+r.getLong(3)+"/"+r.getLong(4)+"/"+r.getLong(5));
        }
        return totals;
    }

    static long time(Statement s,String sql) throws SQLException {
        long[] us = new long[21];
        for (int i=0;i<us.length;i++) {
            long start=System.nanoTime();
            try (var r=s.executeQuery(sql)) { r.next(); r.getLong(1); }
            us[i]=(System.nanoTime()-start)/1000;
        }
        Arrays.sort(us);
        return us[10];
    }
}
