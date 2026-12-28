#!/usr/bin/env python3
"""Offline Retro field observations. One row per fresh, anonymous run through 50 or stop."""
import argparse
import csv
from decimal import Decimal as D, InvalidOperation
from statistics import median

GOAL = D(75500)
COLUMNS = "rota,arma,fator,minutos,encontros,vida_elegivel,xp_final,fim".split(",")


# Classify sessions without storing a player identifier, location or combat log.
DETAILS = ["perfil", "origem", "alvo", "forca"]


def summarize(rows, by_profile=False):
    groups = {}
    for number, row in enumerate(rows, 2):
        detail = any(field in row for field in DETAILS)
        required = COLUMNS + DETAILS if detail else COLUMNS
        if None in row or any(not row.get(key) or not row[key].strip() for key in required):
            raise ValueError(f"linha {number} incompleta")
        try:
            factor, minutes, encounters, hp, xp = [D(row[key]) for key in COLUMNS[2:-1]]
        except InvalidOperation as error:
            raise ValueError(f"linha {number} com valor inválido") from error
        end = row["fim"]
        if (not all(v.is_finite() for v in (factor, minutes, encounters, hp, xp))
                or factor <= 0 or minutes <= 0 or min(encounters, hp, xp) < 0 or encounters != int(encounters)
                or (encounters == 0 and hp > 0) or (hp == 0 and xp > 0)
                or end not in ("marco", "desistencia", "limite") or (xp >= GOAL) != (end == "marco")
                or (end == "limite" and minutes < 60)):
            raise ValueError(f"linha {number} com tempo, saldo ou desfecho incompatível")
        if by_profile and not detail:
            raise ValueError(f"linha {number} sem perfil para comparação")
        if by_profile:
            key = "todas", "todas", factor, (row["perfil"].strip(), "todas", "todos", "todas")
        else:
            key = row["rota"].strip(), row["arma"].strip(), factor, tuple(row.get(k, "").strip() for k in DETAILS)
        groups.setdefault(key, []).append((minutes, encounters/minutes, hp*60/minutes, xp*60/minutes, end))
    if not groups:
        raise ValueError("nenhuma tentativa registrada")
    for (route, weapon, factor, detail), runs in sorted(groups.items()):
        reached = [t for t, *_, outcome in runs if outcome == "marco"]
        rate = median(r[3] for r in runs)
        # Linear projection only for unboosted control samples. Rerun in game before selecting a factor.
        estimate = GOAL * 60 / (45 * rate) if factor == 1 and rate > 0 else None
        within_hour = sum(t <= 60 for t in reached)
        in_window = sum(30 <= t <= 60 for t in reached)
        rates = sorted(r[3] for r in runs)
        # Nearest-rank quartiles include non-finishers. The overall outcome is never a release decision.
        p25 = rates[(len(rates) - 1) // 4]
        p75 = rates[(3 * len(rates) - 1) // 4]
        yield (route, weapon, factor, len(runs), len(reached), within_hour,
               in_window, sum(r[4] == "desistencia" for r in runs),
               min(reached, default=None), median(reached) if reached else None, max(reached, default=None),
               median(r[1] for r in runs), median(r[2] for r in runs), rate, estimate,
               D(100 * within_hour) / len(runs), D(100 * in_window) / len(runs), *detail,
               sum(t < 30 for t in reached), sum(t > 60 for t in reached), sum(r[4] == "limite" for r in runs),
               sum(r[3] == 0 for r in runs), p25, p75)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("arquivo")
    parser.add_argument("--por-perfil", action="store_true",
                        help="Agrega rotas por perfil e fator. Cada tentativa tem o mesmo peso.")
    args = parser.parse_args()
    with open(args.arquivo, encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if reader.fieldnames not in (COLUMNS, COLUMNS + DETAILS):
            parser.error("cabeçalho esperado " + ",".join(COLUMNS) + " com ou sem " + ",".join(DETAILS))
        try:
            results = list(summarize(reader, args.por_perfil))
        except ValueError as error:
            parser.error(str(error))
    import sys
    output = csv.writer(sys.stdout, lineterminator="\n")
    output.writerow("rota,arma,fator,tentativas,atingiram,ate_60,entre_30_e_60,desistencias,min_marco,mediana_marco,max_marco,mediana_encontros_min,mediana_vida_h,mediana_xp_h,projecao_fator_45min,pct_ate_60,pct_entre_30_e_60".split(",") + DETAILS +
                    ["antes_30", "apos_60", "limites", "sem_xp", "p25_xp_h", "p75_xp_h"])
    for values in results:
        output.writerow(f"{v:.4f}" if isinstance(v, D) else v for v in values)
