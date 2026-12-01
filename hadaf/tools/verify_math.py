#!/usr/bin/env python3
"""
HADAF — executable reference for the measurement formulas.

Why this file exists
--------------------
The build sandbox has no JDK and no Android SDK, so the Kotlin unit tests cannot be executed here.
This script is an independent implementation of the same formulas, written in Python, with the same
constants. It serves two purposes:

  1. It computes every golden value that the Kotlin tests assert, so those values are not a copy of
     the implementation they are meant to check.
  2. It documents the arithmetic in a runnable form, so a reviewer can execute it.

What this script does NOT do
----------------------------
It does not run the Kotlin code. A defect that exists only in Kotlin is not caught here. The Kotlin
tests must still run with `./gradlew test` on a machine with the Android toolchain. The honest status
of both is recorded in docs/TEST_RESULTS.md.

Usage:
    python3 tools/verify_math.py
"""
from __future__ import annotations

import math
import sys
from dataclasses import dataclass


# --------------------------------------------------------------------------- descriptive statistics

def mean(values: list[float]) -> float | None:
    return sum(values) / len(values) if values else None


def median(values: list[float]) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    middle = len(ordered) // 2
    if len(ordered) % 2 == 1:
        return ordered[middle]
    return (ordered[middle - 1] + ordered[middle]) / 2.0


def sample_stdev(values: list[float]) -> float | None:
    if len(values) < 2:
        return None
    average = mean(values)
    return math.sqrt(sum((value - average) ** 2 for value in values) / (len(values) - 1))


def coefficient_of_variation_percent(values: list[float]) -> float | None:
    average = mean(values)
    if average is None or abs(average) < 1e-9:
        return None
    deviation = sample_stdev(values)
    return None if deviation is None else deviation / average * 100.0


def median_absolute_deviation(values: list[float]) -> float | None:
    centre = median(values)
    return None if centre is None else median([abs(value - centre) for value in values])


def percentile(values: list[float], p: float) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    if len(ordered) == 1:
        return ordered[0]
    rank = p / 100.0 * (len(ordered) - 1)
    lower = int(rank)
    upper = min(lower + 1, len(ordered) - 1)
    fraction = rank - lower
    return ordered[lower] * (1.0 - fraction) + ordered[upper] * fraction


def excluding_outliers(values: list[float], threshold: float = 3.5) -> list[float]:
    if len(values) < 4:
        return list(values)
    centre = median(values)
    mad = median_absolute_deviation(values)
    if centre is None or mad is None or mad <= 0.0:
        return list(values)
    cutoff = threshold * mad
    return [value for value in values if abs(value - centre) <= cutoff]


# --------------------------------------------------------------------------- signal detection

A = [-3.969683028665376e+01, 2.209460984245205e+02, -2.759285104469687e+02,
     1.383577518672690e+02, -3.066479806614716e+01, 2.506628277459239e+00]
B = [-5.447609879822406e+01, 1.615858368580409e+02, -1.556989798598866e+02,
     6.680131188771972e+01, -1.328068155288572e+01]
C = [-7.784894002430293e-03, -3.223964580411365e-01, -2.400758277161838e+00,
     -2.549732539343734e+00, 4.374664141464968e+00, 2.938163982698783e+00]
D = [7.784695709041462e-03, 3.224671290700398e-01, 2.445134137142996e+00,
     3.754408661907416e+00]


def inverse_normal_cdf(p: float) -> float:
    """Acklam's rational approximation. Same constants as SignalDetection.inverseNormalCdf."""
    if not 0.0 < p < 1.0:
        raise ValueError("probability must be inside (0, 1)")
    lower_break, upper_break = 0.02425, 1.0 - 0.02425
    if p < lower_break:
        q = math.sqrt(-2.0 * math.log(p))
        return (((((C[0] * q + C[1]) * q + C[2]) * q + C[3]) * q + C[4]) * q + C[5]) / \
               ((((D[0] * q + D[1]) * q + D[2]) * q + D[3]) * q + 1.0)
    if p <= upper_break:
        q = p - 0.5
        r = q * q
        return (((((A[0] * r + A[1]) * r + A[2]) * r + A[3]) * r + A[4]) * r + A[5]) * q / \
               (((((B[0] * r + B[1]) * r + B[2]) * r + B[3]) * r + B[4]) * r + 1.0)
    q = math.sqrt(-2.0 * math.log(1.0 - p))
    return -(((((C[0] * q + C[1]) * q + C[2]) * q + C[3]) * q + C[4]) * q + C[5]) / \
           ((((D[0] * q + D[1]) * q + D[2]) * q + D[3]) * q + 1.0)


@dataclass
class Sensitivity:
    d_prime: float
    criterion: float
    correction_applied: bool


def sensitivity(hits: int, misses: int, false_alarms: int, correct_rejections: int) -> Sensitivity | None:
    signal = hits + misses
    noise = false_alarms + correct_rejections
    if signal <= 0 or noise <= 0:
        return None
    raw_hit = hits / signal
    raw_fa = false_alarms / noise
    needs = raw_hit >= 1.0 or raw_fa <= 0.0
    if needs:
        hit_rate = (hits + 0.5) / (signal + 1.0)
        fa_rate = (false_alarms + 0.5) / (noise + 1.0)
    else:
        hit_rate, fa_rate = raw_hit, raw_fa
    return Sensitivity(
        d_prime=inverse_normal_cdf(hit_rate) - inverse_normal_cdf(fa_rate),
        criterion=-0.5 * (inverse_normal_cdf(hit_rate) + inverse_normal_cdf(fa_rate)),
        correction_applied=needs,
    )


# --------------------------------------------------------------------------- alignment

def alignment_counts(target: str, typed: str) -> dict[str, int]:
    """Levenshtein with a backtrace, counting operations. Mirrors TextAlignment.summarize."""
    rows, columns = len(target) + 1, len(typed) + 1
    cost = [[0] * columns for _ in range(rows)]
    for row in range(rows):
        cost[row][0] = row
    for column in range(columns):
        cost[0][column] = column
    for row in range(1, rows):
        for column in range(1, columns):
            if target[row - 1] == typed[column - 1]:
                cost[row][column] = cost[row - 1][column - 1]
            else:
                cost[row][column] = 1 + min(
                    cost[row - 1][column - 1],
                    cost[row - 1][column],
                    cost[row][column - 1],
                )
    counts = {"MATCH": 0, "SUBSTITUTE": 0, "INSERT": 0, "DELETE": 0}
    row, column = len(target), len(typed)
    while row > 0 or column > 0:
        if row > 0 and column > 0 and target[row - 1] == typed[column - 1] \
                and cost[row][column] == cost[row - 1][column - 1]:
            counts["MATCH"] += 1
            row, column = row - 1, column - 1
        elif row > 0 and column > 0 and cost[row][column] == cost[row - 1][column - 1] + 1:
            counts["SUBSTITUTE"] += 1
            row, column = row - 1, column - 1
        elif row > 0 and cost[row][column] == cost[row - 1][column] + 1:
            counts["DELETE"] += 1
            row -= 1
        else:
            counts["INSERT"] += 1
            column -= 1
    return counts


# --------------------------------------------------------------------------- typing

CHARS_PER_WORD = 5.0


def typing_metrics(target: str, typed: str, active_micros: int) -> dict[str, float]:
    counts = alignment_counts(target, typed)
    minutes = max(active_micros / 60_000_000.0, 1.0 / 60.0)
    return {
        "gross_wpm": (len(typed) / CHARS_PER_WORD) / minutes,
        "net_wpm": (counts["MATCH"] / CHARS_PER_WORD) / minutes,
        "cpm": len(typed) / minutes,
        "accuracy": counts["MATCH"] / len(target) * 100.0 if target else 0.0,
        "correct": counts["MATCH"],
        "incorrect": counts["SUBSTITUTE"] + counts["INSERT"],
    }


# --------------------------------------------------------------------------- adaptive rules

RAISE_ACCURACY = 85.0
LOWER_ACCURACY = 60.0
FATIGUE_EXCLUSION_RATE = 0.25
MIN_COMPLETION = 0.80
MIN_VALID_TRIALS = 10


def adaptation_decision(evidence: list[dict], current_level: int) -> tuple[int, str]:
    """Returns (new level, rule id). Mirrors AdaptiveEngine.decide for the tested paths."""
    relevant = [item for item in evidence if item["difficulty"] == current_level]
    if len(relevant) < 2 or any(item["valid"] < MIN_VALID_TRIALS for item in relevant):
        return current_level, "R0-insufficient-data"
    latest, previous = relevant[0], relevant[1]

    def rate(item: dict) -> float:
        total = item["valid"] + item["excluded"]
        return 0.0 if total == 0 else item["excluded"] / total

    if rate(latest) > FATIGUE_EXCLUSION_RATE and latest["completion"] < MIN_COMPLETION:
        return max(1, current_level - 1), "R5-fatigue"
    if latest["accuracy"] is not None and latest["accuracy"] < LOWER_ACCURACY:
        return max(1, current_level - 1), "R4-lower-struggle"

    def qualifies(item: dict) -> bool:
        return (
            item["accuracy"] is not None
            and item["accuracy"] >= RAISE_ACCURACY
            and rate(item) <= FATIGUE_EXCLUSION_RATE
            and item["completion"] >= MIN_COMPLETION
            and item["valid"] >= MIN_VALID_TRIALS
        )

    if qualifies(latest) and qualifies(previous):
        return min(10, current_level + 1), "R2-raise-mastery"
    if qualifies(latest) != qualifies(previous):
        return current_level, "R6-hold-unstable"
    return current_level, "R1-hold-learning"


# --------------------------------------------------------------------------- checks

@dataclass
class Check:
    name: str
    expected: float
    actual: float
    tolerance: float = 1e-6

    @property
    def ok(self) -> bool:
        return abs(self.expected - self.actual) <= self.tolerance


def run_checks() -> list[Check]:
    sample = [120.0, 140.0, 160.0, 200.0, 400.0]
    steady = [100.0, 110.0, 90.0, 100.0]
    checks: list[Check] = [
        Check("mean(sample)", 204.0, mean(sample) or 0.0),
        Check("median(sample)", 160.0, median(sample) or 0.0),
        Check("median even", 2.5, median([1.0, 2.0, 3.0, 10.0]) or 0.0),
        Check("sd(sample)", 113.4900, sample_stdev(sample) or 0.0, 1e-3),
        Check("cv(steady)", 8.1649, coefficient_of_variation_percent(steady) or 0.0, 1e-3),
        Check("mad(sample)", 40.0, median_absolute_deviation(sample) or 0.0),
        Check("p50", 25.0, percentile([10.0, 20.0, 30.0, 40.0], 50.0) or 0.0),
        Check("z(0.5)", 0.0, inverse_normal_cdf(0.5), 1e-6),
        Check("z(0.975)", 1.95996, inverse_normal_cdf(0.975), 1e-4),
        Check("z(0.025)", -1.95996, inverse_normal_cdf(0.025), 1e-4),
        Check("d' balanced", 0.0, (sensitivity(10, 10, 10, 10) or Sensitivity(0, 0, False)).d_prime),
                Check("d' corrected", 3.9615, (sensitivity(20, 0, 0, 20) or Sensitivity(0, 0, False)).d_prime, 1e-3),
        Check("d' good responder", 2.1232, (sensitivity(18, 2, 4, 16) or Sensitivity(0, 0, False)).d_prime, 1e-3),
    ]

    # Outlier removal must drop the 900 and keep six values.
    kept = excluding_outliers([100.0, 102.0, 98.0, 101.0, 99.0, 100.0, 900.0])
    checks.append(Check("outlier count", 6, float(len(kept))))

    # Alignment counts.
    counts = alignment_counts("hello", "hallo")
    checks.append(Check("substitutions", 1, float(counts["SUBSTITUTE"])))
    checks.append(Check("matches", 4, float(counts["MATCH"])))
    checks.append(Check("deletion", 1, float(alignment_counts("hello", "helo")["DELETE"])))
    checks.append(Check("insertion", 1, float(alignment_counts("helo", "hello")["INSERT"])))

    # Typing speed: 50 characters in 30 seconds is 20 wpm and 100 cpm.
    typing = typing_metrics("a" * 50, "a" * 50, 30_000_000)
    checks.append(Check("net wpm", 20.0, typing["net_wpm"], 1e-6))
    checks.append(Check("cpm", 100.0, typing["cpm"], 1e-6))
    checks.append(Check("accuracy", 100.0, typing["accuracy"], 1e-6))

    # Adaptive engine paths.
    strong = {"difficulty": 2, "accuracy": 92.0, "valid": 20, "excluded": 1, "completion": 1.0}
    weak = {"difficulty": 2, "accuracy": 55.0, "valid": 20, "excluded": 1, "completion": 1.0}
    middle = {"difficulty": 2, "accuracy": 74.0, "valid": 20, "excluded": 1, "completion": 1.0}
    checks.append(Check("raise to 3", 3.0, float(adaptation_decision([strong, strong], 2)[0])))
    checks.append(Check("lower to 1", 1.0, float(adaptation_decision([weak, weak], 2)[0])))
    checks.append(Check("hold at 2", 2.0, float(adaptation_decision([middle, middle], 2)[0])))
    checks.append(Check("hold with one session", 2.0, float(adaptation_decision([strong], 2)[0])))
    # One strong session followed by a middling one must hold, not raise or lower.
    checks.append(
        Check(
            "unstable rule id",
            1.0,
            float(adaptation_decision([strong, middle], 2)[1] == "R6-hold-unstable"),
        ),
    )
    return checks


def main() -> int:
    checks = run_checks()
    failures = [check for check in checks if not check.ok]
    for check in checks:
        status = "ok  " if check.ok else "FAIL"
        print(f"{status} {check.name:26s} expected={check.expected:<12.4f} actual={check.actual:.4f}")
    print(f"\n{len(checks) - len(failures)}/{len(checks)} reference checks passed")
    if failures:
        print("The Kotlin golden values in app/src/test must be updated if a formula changed on purpose.")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
