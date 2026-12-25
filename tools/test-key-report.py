#!/usr/bin/env python3
"""Exercises the read-only report with both thresholds, inactive sources and a zero owner."""
import csv
import io
import sqlite3
import tempfile
from pathlib import Path
from test_key_report import report

one = "00000000-0000-0000-0000-000000000001"
two = "00000000-0000-0000-0000-000000000002"
with tempfile.TemporaryDirectory() as work:
    base = Path(work)
    db = base / "report.sqlite"
    roster = base / "players"
    roster.write_text(one + "\n" + two + "\n")
    conn = sqlite3.connect(db)
    conn.executescript("""
        CREATE TABLE pokemon_action(root TEXT PRIMARY KEY, player TEXT, skill TEXT, stamp INTEGER, day TEXT, week TEXT);
        CREATE TABLE pokemon_test_event(seq INTEGER PRIMARY KEY, root TEXT UNIQUE REFERENCES pokemon_action(root),
             policy TEXT, decision TEXT, key_id TEXT);
    """)
    for i in range(1, 30):
        conn.execute("INSERT INTO pokemon_action VALUES(?,?,?,?,?,?)",
                     (str(i),one,"researcher" if i%2 else "trainer",min(i,28)*60000,"d","w"))
        key = "teste2" if i == 28 else "teste1" if i%7 == 0 else None
        conn.execute("INSERT INTO pokemon_test_event VALUES(?,?,?,?,?)",
                     (i,str(i),"field-7-v1","MARK" if i<29 else "SAME_MINUTE",key))
    conn.commit()
    before = db.read_bytes()
    out = io.StringIO()
    report(db, roster, out)
    rows = list(csv.DictReader(io.StringIO(out.getvalue())))
    assert len(rows) == 36
    real, sim = rows[:2]
    assert real["teste1"] == "3" and real["teste2"] == "1" and real["SAME_MINUTE"] == "1"
    assert real["segundos_ate_primeiro"] == "360.0" and sim["segundos_ate_primeiro"] == "420.0"
    assert sim["creditos"] == "3" and real["minutos_qualificados"] == "28"
    assert all(r["creditos"] == "0" for r in rows if r["jogador"] == two)
    assert {r["fonte"] for r in rows if r["cobertura"] == "instrumentada"} == {"total","researcher","trainer"}
    assert db.read_bytes() == before
    conn.execute("UPDATE pokemon_test_event SET key_id=NULL WHERE seq=7")
    conn.commit()
    try:
        report(db, roster, io.StringIO())
        raise AssertionError("Divergence was not rejected")
    except ValueError:
        pass
    conn.close()
    print("PASS 7/8 replay, split sources, zeros, reasons, delays, no writes and divergence rejection")
