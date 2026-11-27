import random
import unittest

from settleup.optimizer import Transfer, apply_transfers, resolve_strategy, settle


def random_balances(rng, n, magnitude=50):
    values = [rng.randint(-magnitude, magnitude) * 100 for _ in range(n - 1)]
    values.append(-sum(values))
    return {f"p{i:02d}": v for i, v in enumerate(values)}


def brute_force_min_transfers(balances):
    """Independent reference: n - (max zero-sum groups), by trying every
    set partition. Exponential, only usable for tiny inputs."""
    values = [v for v in balances.values() if v != 0]

    def partitions(items):
        if not items:
            yield []
            return
        first, rest = items[0], items[1:]
        for part in partitions(rest):
            for i in range(len(part)):
                yield part[:i] + [[first] + part[i]] + part[i + 1:]
            yield [[first]] + part

    best = 0
    for partition in partitions(values):
        if all(sum(group) == 0 for group in partition):
            best = max(best, len(partition))
    return len(values) - best


class SettleTest(unittest.TestCase):
    def assertSettles(self, balances, transfers):
        self.assertTrue(all(v == 0 for v in apply_transfers(balances, transfers).values()))

    def test_already_even(self):
        for strategy in ("exact", "greedy"):
            self.assertEqual(settle({"A": 0, "B": 0}, strategy), [])
            self.assertEqual(settle({}, strategy), [])

    def test_simple_case(self):
        self.assertEqual(settle({"A": 500, "B": -500}), [Transfer("B", "A", 500)])

    def test_exact_beats_greedy(self):
        # {D, B} and {A, C, E} are independent zero-sum groups: 1 + 2 = 3
        # transfers. Greedy pairs the biggest creditor and debtor and needs 4.
        balances = {"A": 1200, "B": -900, "C": -800, "D": 900, "E": -400}
        exact = settle(balances, "exact")
        greedy = settle(balances, "greedy")
        self.assertEqual(len(exact), 3)
        self.assertEqual(len(greedy), 4)
        self.assertSettles(balances, exact)
        self.assertSettles(balances, greedy)

    def test_exact_matches_brute_force(self):
        rng = random.Random(7)
        for _ in range(300):
            balances = random_balances(rng, rng.randint(1, 7), magnitude=6)
            with self.subTest(balances=balances):
                transfers = settle(balances, "exact")
                self.assertSettles(balances, transfers)
                self.assertEqual(len(transfers), brute_force_min_transfers(balances))

    def test_properties_on_larger_inputs(self):
        rng = random.Random(2026)
        for _ in range(100):
            balances = random_balances(rng, rng.randint(2, 12), magnitude=20)
            nonzero = sum(1 for v in balances.values() if v)
            exact, greedy = settle(balances, "exact"), settle(balances, "greedy")
            self.assertSettles(balances, exact)
            self.assertSettles(balances, greedy)
            self.assertLessEqual(len(exact), len(greedy))
            self.assertLessEqual(len(greedy), max(nonzero - 1, 0))
            for t in exact + greedy:
                self.assertGreater(balances[t.creditor], 0)
                self.assertLess(balances[t.debtor], 0)

    def test_deterministic(self):
        balances = random_balances(random.Random(1), 10)
        reordered = dict(reversed(list(balances.items())))
        self.assertEqual(settle(balances, "exact"), settle(reordered, "exact"))
        self.assertEqual(settle(balances, "greedy"), settle(reordered, "greedy"))

    def test_auto_falls_back_to_greedy_for_large_groups(self):
        balances = random_balances(random.Random(3), 40)
        self.assertEqual(resolve_strategy(balances, "auto"), "greedy")
        transfers = settle(balances, "auto")
        self.assertSettles(balances, transfers)

    def test_rejects_unbalanced_input_and_unknown_strategy(self):
        with self.assertRaisesRegex(ValueError, "sum to zero"):
            settle({"A": 100, "B": -50})
        with self.assertRaisesRegex(ValueError, "unknown strategy"):
            settle({}, "magic")


if __name__ == "__main__":
    unittest.main()
