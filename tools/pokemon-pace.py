#!/usr/bin/env python3
"""Deterministic one-hour/day scenarios. No server or player input. Does not set rates."""
from collections import Counter, deque
from math import ceil

thresholds = {n: (n - 1) * (30 + 2 * (n - 2)) for n in (5, 10, 30, 50)}
assert list(thresholds.values()) == [144, 414, 2494, 6174]


def simulate(name, cycle, timings, window=2):
    total, reached = 0, {}
    for day in range(1, 501):
        daily = Counter()
        paid, blocked, recent = 0, 0, deque()
        for i, t in enumerate(timings):
            while recent and t - recent[0] >= 60:
                recent.popleft()
            species, awards = cycle(i, day)
            n = daily[species]
            if len(recent) >= window or n >= len(awards) or paid >= 720:
                blocked += 1
                continue
            recent.append(t)
            award = min(awards[n], 720 - paid, 6174 - total)
            daily[species] += 1
            total += award
            paid += award
            for level, threshold in thresholds.items():
                if total >= threshold:
                    reached.setdefault(level, day)
            if total == 6174:
                break
        if day == 1:
            first, skipped = paid, blocked
        if total == 6174:
            break
    print(name, first, skipped, *(reached.get(n, "-") for n in thresholds), sep=",")
    return first, reached


print("cenario,xp_primeira_hora,recusas_primeira_hora,d5,d10,d30,d50")
simulate("iniciante 6 capturas diferentes", lambda i,d: (i, [12]), range(0,3600,600))
simulate("colecionador 30 capturas 6 especies", lambda i,d: (i%6, [12,12,12,6,6]), range(0,3600,120))
simulate("pesca 20 encontros 4 especies", lambda i,d: (i%4, [10,10,10,5,5]), range(0,3600,180))
simulate("evolucao 3 por dia no mesmo caminho",
         lambda i,d: (1, [36 if d == 1 else 24,24,24]), range(0,3600,1200))
for count in (1, 3, 6):
    # Assume two distinct paid PvW wins per selected partner. No friendship included.
    _, levels = simulate(f"duplas {count} parceiros", lambda i,d: (1, [30]*3), range(0,600*count,600))
    assert levels[50] == ceil(6174 / (30 * min(count, 3)))
for count in (1, 6, 86):
    print(f"# {count} parceiros apenas com amizade, teto vitalicio de {min(6174, 72*count)} XP")
# Four batches, five eggs of a different species per batch. Compare one change at a time.
times = [batch*900 + egg for batch in range(4) for egg in range(5)]
for name, awards, window in [("atual", [10]*3, 2), ("cota 5", [10]*3+[5]*2, 2), ("janela 5", [10]*3, 5)]:
    simulate("criador em lotes " + name, lambda i,d: (i//5, awards), times, window)
    simulate("criador espaçado " + name, lambda i,d: (i//5, awards), range(0,3600,180), window)
