#!/usr/bin/env python3
"""Offline administrator report. Run against a consistent SQLite copy and the roster used in that period."""
import argparse
import collections
import csv
import sqlite3
import sys
import uuid
from pathlib import Path

POLICY = "field-7-v1"
EXCLUDED = ("INVALID_ROOT", "NO_XP", "LATE", "SAME_MINUTE", "DAILY", "WEEKLY")
SOURCES = {
    "researcher": "instrumentada",
    "trainer": "instrumentada",
    "ore": "sem_diario_de_origem",
    "vanilla_manual_fish": "sem_prova_de_pesca_manual",
    "pier_afk": "excluida_sem_instrumentacao",
    "dungeon_win": "sem_liquidacao_autoritativa",
    "hunter": "captura_bloqueada",
    "breeder": "sem_serial_de_ovo",
}


def roster(path):
    players = []
    for line in path.read_text(encoding="utf8").splitlines():
        text = line.strip()
        if not text or text.startswith("#"):
            continue
        owner = uuid.UUID(text)
        if not owner.int or str(owner) != text.lower() or str(owner) in players:
            raise ValueError("Invalid or duplicate UUID")
        players.append(str(owner))
    if not 1 <= len(players) <= 4:
        raise ValueError("Provide the roster of 1–4 UUIDs used in the pilot")
    return players


def aggregate(db, players, context):
    # A rejected duplicate is not another opportunity. Events are replayed in SQL commit order.
    stats = collections.defaultdict(collections.Counter)
    starts = {}
    emitted = {}
    for who in players:
        events = list(db.execute("""
            SELECT a.skill,a.stamp,a.day,a.week,t.decision,t.key_id
            FROM pokemon_test_event t JOIN pokemon_action a ON t.root=a.root
            WHERE a.player=? AND t.policy=? ORDER BY t.seq
        """, (who, POLICY)))
        for threshold in (7, 8):
            marks = earned = 0
            last = -1
            days, weeks = collections.Counter(), collections.Counter()
            for source, stamp, day, week, observed, key in events:
                if source not in ("researcher", "trainer") or observed not in (*EXCLUDED, "MARK"):
                    raise ValueError("Unsupported journal source or decision")
                minute = stamp // 60000
                rows = [(who, s, threshold) for s in (source, "total")]
                for slot in rows:
                    stats[slot]["observed"] += 1
                reason = observed if observed in ("INVALID_ROOT", "NO_XP") else None
                actual_key = None
                if reason is None:
                    for slot in rows:
                        stats[slot]["eligible"] += 1
                        starts.setdefault(slot, stamp)
                    if minute < last:
                        reason = "LATE"
                    elif minute == last:
                        reason = "SAME_MINUTE"
                    elif days[day] >= 18:
                        reason = "DAILY"
                    elif weeks[week] >= 126:
                        reason = "WEEKLY"
                    else:
                        reason = "MARK"
                        marks += 1
                        last = minute
                        if marks % threshold == 0:
                            earned += 1
                            actual_key = "teste2" if earned % 4 == 0 else "teste1"
                            days[day] += 1
                            weeks[week] += 1
                            for slot in rows:
                                emitted.setdefault(slot, stamp)
                                stats[slot][actual_key] += 1
                for slot in rows:
                    stats[slot][reason] += 1
                if threshold == 7 and (reason != observed or actual_key != key):
                    raise ValueError("Decision mismatch. Inspect the journal before reporting.")
    for who in players:
        for source, status in {"total": "instrumentada", **SOURCES}.items():
            for threshold in (7, 8):
                slot = who, source, threshold
                row = stats[slot]
                if status == "instrumentada" and context == "blocked":
                    status = "bloqueada_por_contexto"
                delay = (emitted[slot] - starts[slot]) / 1000 if slot in emitted else ""
                yield [who, source, POLICY if threshold == 7 else "field-8-v1-sim",
                       "real_teste" if threshold == 7 else "simulacao", status,
                       row["observed"], row["eligible"], row["MARK"], row["teste1"], row["teste2"],
                       row["teste1"] + row["teste2"], delay, *(row[r] for r in EXCLUDED)]


def report(path, roster_path, output, context="field"):
    players = roster(roster_path)
    db = sqlite3.connect(path.resolve(strict=True).as_uri() + "?mode=ro", uri=True)
    try:
        db.execute("PRAGMA query_only=ON")
        db.execute("BEGIN")
        if db.execute("PRAGMA foreign_key_check(pokemon_test_event)").fetchone():
            raise ValueError("Orphan credit decision")
        records = list(aggregate(db, players, context))
    finally:
        db.close()
    writer = csv.writer(output)
    writer.writerow(["jogador", "fonte", "politica", "modo", "cobertura", "recibos", "oportunidades",
                     "minutos_qualificados", "teste1", "teste2", "creditos", "segundos_ate_primeiro", *EXCLUDED])
    writer.writerows(records)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("roster", type=Path)
    parser.add_argument("--context", choices=["field", "blocked"], required=True,
                        help="Recorded deployment context for interpreting zero counts. Does not change replay.")
    args = parser.parse_args()
    report(args.database, args.roster, sys.stdout, args.context)
