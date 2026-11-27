import random
import unittest

from settleup.ledger import Expense, compute_balances, count_pairwise_debts, split_weighted


class SplitWeightedTest(unittest.TestCase):
    def test_equal_split_distributes_leftover_cents_in_listed_order(self):
        self.assertEqual(split_weighted(1000, {"A": 1, "B": 1, "C": 1}),
                         {"A": 334, "B": 333, "C": 333})
        self.assertEqual(split_weighted(1000, {"C": 1, "B": 1, "A": 1}),
                         {"C": 334, "B": 333, "A": 333})

    def test_weighted_split(self):
        self.assertEqual(split_weighted(900, {"A": 2, "B": 1}), {"A": 600, "B": 300})

    def test_always_sums_exactly_and_is_within_one_cent_of_fair(self):
        rng = random.Random(42)
        for _ in range(500):
            amount = rng.randint(0, 10**7)
            weights = {f"p{i}": rng.randint(1, 5) for i in range(rng.randint(1, 9))}
            parts = split_weighted(amount, weights)
            self.assertEqual(sum(parts.values()), amount)
            total = sum(weights.values())
            for name, part in parts.items():
                self.assertLess(abs(part - amount * weights[name] / total), 1)

    def test_rejects_invalid_weights(self):
        with self.assertRaises(ValueError):
            split_weighted(100, {})
        with self.assertRaises(ValueError):
            split_weighted(100, {"A": 0})


class ExpenseTest(unittest.TestCase):
    def test_shares_must_match_amount(self):
        with self.assertRaisesRegex(ValueError, "shares sum to 90"):
            Expense("x", "A", 100, {"A": 50, "B": 40})


class BalancesTest(unittest.TestCase):
    def setUp(self):
        self.expenses = [
            Expense("Dinner", "A", 3000, {"A": 1000, "B": 1000, "C": 1000}),
            Expense("Taxi", "B", 1500, {"B": 750, "C": 750}),
        ]

    def test_compute_balances(self):
        self.assertEqual(compute_balances(self.expenses), {"A": 2000, "B": -250, "C": -1750})

    def test_balances_always_sum_to_zero(self):
        self.assertEqual(sum(compute_balances(self.expenses).values()), 0)

    def test_pairwise_debts_net_within_each_pair(self):
        # B owes A 10, C owes A 10, C owes B 7.50 -> three pairs
        self.assertEqual(count_pairwise_debts(self.expenses), 3)
        offsetting = [
            Expense("x", "A", 1000, {"B": 1000}),
            Expense("y", "B", 1000, {"A": 1000}),
        ]
        self.assertEqual(count_pairwise_debts(offsetting), 0)


if __name__ == "__main__":
    unittest.main()
