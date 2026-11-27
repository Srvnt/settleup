"""Turning a list of expenses into per-person net balances."""

from __future__ import annotations

from collections import defaultdict
from collections.abc import Iterable, Mapping
from dataclasses import dataclass, field


@dataclass(frozen=True)
class Expense:
    """One shared purchase.

    ``shares`` maps each participant to the cents they owe for this expense
    and must sum exactly to ``amount``.
    """

    description: str
    paid_by: str
    amount: int
    shares: Mapping[str, int] = field(default_factory=dict)

    def __post_init__(self) -> None:
        if self.amount < 0:
            raise ValueError("amount must not be negative")
        if not self.shares:
            raise ValueError("an expense needs at least one participant")
        if sum(self.shares.values()) != self.amount:
            raise ValueError(
                f"shares sum to {sum(self.shares.values())} cents "
                f"but the amount is {self.amount} cents"
            )


def split_weighted(amount: int, weights: Mapping[str, int]) -> dict[str, int]:
    """Split ``amount`` cents proportionally to integer ``weights``.

    Uses the largest-remainder method so the parts always sum to exactly
    ``amount``. Leftover cents go to the largest fractional remainders, ties
    broken by the order the participants were listed - so the result is
    deterministic and nobody is ever off by more than one cent.
    """
    if not weights:
        raise ValueError("cannot split between zero participants")
    if any(w <= 0 for w in weights.values()):
        raise ValueError("weights must be positive integers")

    total_weight = sum(weights.values())
    names = list(weights)
    base: dict[str, int] = {}
    remainders: list[tuple[int, int, str]] = []
    for index, name in enumerate(names):
        quotient, remainder = divmod(amount * weights[name], total_weight)
        base[name] = quotient
        remainders.append((-remainder, index, name))

    leftover = amount - sum(base.values())
    for _, _, name in sorted(remainders)[:leftover]:
        base[name] += 1
    return base


def split_exact(amount: int, parts: Mapping[str, int]) -> dict[str, int]:
    """Validate an explicit per-person split."""
    if sum(parts.values()) != amount:
        raise ValueError(
            f"exact shares add up to {sum(parts.values())} cents, "
            f"expected {amount} cents"
        )
    return dict(parts)


def compute_balances(expenses: Iterable[Expense]) -> dict[str, int]:
    """Net balance per person: positive means they are owed money."""
    balances: dict[str, int] = defaultdict(int)
    for expense in expenses:
        balances[expense.paid_by] += expense.amount
        for person, share in expense.shares.items():
            balances[person] -= share
    return dict(sorted(balances.items()))


def count_pairwise_debts(expenses: Iterable[Expense]) -> int:
    """How many transfers would be needed if everyone just paid back each
    payer directly (netting only within each pair of people).

    This is the naive baseline the optimizer is compared against.
    """
    owed: dict[tuple[str, str], int] = defaultdict(int)
    for expense in expenses:
        for person, share in expense.shares.items():
            if person == expense.paid_by or share == 0:
                continue
            a, b = sorted((person, expense.paid_by))
            owed[(a, b)] += share if person == a else -share
    return sum(1 for value in owed.values() if value != 0)
