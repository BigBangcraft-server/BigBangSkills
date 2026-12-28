#!/usr/bin/env python3
"""Regressions for the anonymous field sample, independent of game launchers."""
from decimal import Decimal
from pathlib import Path
import runpy
import unittest

pace = runpy.run_path(str(Path(__file__).with_name("ritmo-espadas.py")))
summarize = pace["summarize"]


def sample(minutes="60", xp="1800", end="limite", **extra):
    values = ("controle", "ferro", "1", minutes, "45", "900", xp, end)
    return dict(zip(pace["COLUMNS"], values), **extra)


class PaceTest(unittest.TestCase):
    def test_limits_and_exits_remain_in_denominator(self):
        runs = [sample("30", "75500", "marco"), sample("60", "75500", "marco"),
                sample("29", "75700", "marco"), sample("61", "75501", "marco"),
                sample(), sample("12", "0", "desistencia")]
        result, = summarize(runs)
        self.assertEqual(result[3:8], (6, 4, 3, 2, 1))
        self.assertEqual(result[9], Decimal(45))
        self.assertEqual(result[15:17], (Decimal(50), Decimal(100) / 3))

    def test_control_is_projection_only(self):
        self.assertEqual(round(next(summarize([sample()]))[14], 4), Decimal("55.9259"))
        for trial in (sample(xp="0", encontros="0", vida_elegivel="0"), sample(fator="3")):
            self.assertIsNone(next(summarize([trial]))[14])

    def test_target_and_profile_separate_different_populations(self):
        data = dict(perfil="iniciante", origem="natural", alvo="zumbi", forca="cheia")
        runs = [sample(**data)] + [sample(**(data | {key: "outro"})) for key in data]
        self.assertEqual(len(list(summarize(runs))), 5)

    def test_profile_summary_weights_attempts_and_counts_all_outcomes(self):
        data = dict(perfil="iniciante", origem="natural", alvo="zumbi", forca="cheia")
        runs = [sample("60", "75500", "marco", rota="norte", **data),
                sample("29", "75500", "marco", rota="sul", **data),
                sample("12", "0", "desistencia", rota="sul", **data),
                sample(rota="sul", **data)]
        result, = summarize(runs, by_profile=True)
        self.assertEqual(result[3:8], (4, 2, 2, 1, 1))
        self.assertEqual(result[15:17], (50, 25))
        self.assertEqual(result[-6:], (1, 0, 1, 1, 0, 75500))
        runs.extend([sample(**(data | {"perfil": "veterano"})), sample(fator="3", **data)])
        self.assertEqual(len(list(summarize(runs, by_profile=True))), 3)

    def test_profile_summary_requires_labeled_profiles(self):
        with self.assertRaisesRegex(ValueError, "sem perfil"):
            list(summarize([sample()], by_profile=True))

    def test_rejects_inconsistent_data(self):
        for trial in (sample(perfil="incompleto"), sample("59"), sample(fator="NaN"),
                      sample(encontros="1.5"), sample(vida_elegivel="0"), sample(xp="75500"),
                      sample(end="marco"), sample(encontros="0"), sample(fator="abc")):
            with self.assertRaisesRegex(ValueError, "linha 2"):
                list(summarize([trial]))


if __name__ == "__main__":
    unittest.main()
