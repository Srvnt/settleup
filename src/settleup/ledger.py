from __future__ import annotations

from collections import defaultdict
from collections.abc import Iterable, Mapping
from dataclasses import dataclass, field


@dataclass(frozen=True)
class Expense:
    description: str
    paid_by: str
    amount: int
    shares: Mapping[str, int] = field(default_factory=dict)

    def __post_init__(self) -> None:
        if self.amount < 0:
            raise ValueError("amount must not be negative")
        if not self.shares:
            raise ValueError("an expense needs at least one participant")
        total = sum(self.shares.values())
        if total != self.amount:
            raise ValueError(f"shares sum to {total} cents but the amount is {self.amount} cents")


def split_weighted(amount: int, weights: Mapping[str, int]) -> dict[str, int]:
    if not weights:
        raise ValueError("cannot split between zero participants")
    if any(w <= 0 for w in weights.values()):
        raise ValueError("weights must be positive integers")

    total_weight = sum(weights.values())
    shares: dict[str, int] = {}
    remainders = []
    for index, (name, weight) in enumerate(weights.items()):
        shares[name], remainder = divmod(amount * weight, total_weight)
        remainders.append((-remainder, index, name))

    for _, _, name in sorted(remainders)[: amount - sum(shares.values())]:
        shares[name] += 1
    return shares


def split_exact(amount: int, parts: Mapping[str, int]) -> dict[str, int]:
    total = sum(parts.values())
    if total != amount:
        raise ValueError(f"exact shares add up to {total} cents, expected {amount} cents")
    return dict(parts)


def compute_balances(expenses: Iterable[Expense]) -> dict[str, int]:
    balances: dict[str, int] = defaultdict(int)
    for expense in expenses:
        balances[expense.paid_by] += expense.amount
        for person, share in expense.shares.items():
            balances[person] -= share
    return dict(sorted(balances.items()))


def count_pairwise_debts(expenses: Iterable[Expense]) -> int:
    owed: dict[tuple[str, str], int] = defaultdict(int)
    for expense in expenses:
        for person, share in expense.shares.items():
            if person == expense.paid_by or share == 0:
                continue
            pair = tuple(sorted((person, expense.paid_by)))
            owed[pair] += share if person == pair[0] else -share
    return sum(1 for value in owed.values() if value)
