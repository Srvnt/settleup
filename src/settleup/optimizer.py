"""Finding the fewest transfers that settle every balance.

The problem
-----------
Given net balances that sum to zero, find a list of transfers
(debtor -> creditor, amount) that brings everyone to zero using as few
transfers as possible.

Key insight
-----------
Any group of ``k`` people whose balances sum to zero can always be settled
with ``k - 1`` transfers, and never fewer. So if the ``n`` non-zero balances
are partitioned into ``g`` disjoint zero-sum groups, ``n - g`` transfers are
needed. Minimising transfers is therefore the same as *maximising the
number of zero-sum groups*. That is NP-hard in general (it contains
subset-sum), but for the group sizes people actually split bills with, an
exact O(2^n * n) bitmask dynamic program is instant.

Strategies
----------
``exact``  - the bitmask DP; provably minimal.
``greedy`` - repeatedly match the largest creditor with the largest debtor;
             O(n log n), at most ``n - 1`` transfers, usually near-optimal.
``auto``   - ``exact`` when there are few enough people, else ``greedy``.
"""

from __future__ import annotations

import heapq
from collections.abc import Iterable, Mapping
from dataclasses import dataclass

EXACT_LIMIT = 16
"""Largest number of non-zero balances ``auto`` will solve exactly.
2^16 states x 16 people is well under a second in pure Python."""

STRATEGIES = ("auto", "exact", "greedy")


@dataclass(frozen=True, order=True)
class Transfer:
    debtor: str
    creditor: str
    amount: int

    def __post_init__(self) -> None:
        if self.amount <= 0:
            raise ValueError("transfer amount must be positive")
        if self.debtor == self.creditor:
            raise ValueError("cannot transfer money to yourself")


def settle(
    balances: Mapping[str, int],
    strategy: str = "auto",
    *,
    exact_limit: int = EXACT_LIMIT,
) -> list[Transfer]:
    """Return transfers that settle ``balances`` (positive = is owed)."""
    if strategy not in STRATEGIES:
        raise ValueError(f"unknown strategy {strategy!r}; choose from {STRATEGIES}")
    total = sum(balances.values())
    if total != 0:
        raise ValueError(f"balances must sum to zero, got {total} cents")

    nonzero = {name: value for name, value in balances.items() if value != 0}
    if strategy == "greedy" or (strategy == "auto" and len(nonzero) > exact_limit):
        transfers = _greedy(nonzero)
    else:
        transfers = _exact(nonzero)
    return sorted(transfers)


def resolve_strategy(balances: Mapping[str, int], strategy: str,
                     exact_limit: int = EXACT_LIMIT) -> str:
    """Which concrete strategy ``settle`` will use for these balances."""
    if strategy != "auto":
        return strategy
    nonzero = sum(1 for value in balances.values() if value != 0)
    return "exact" if nonzero <= exact_limit else "greedy"


def apply_transfers(
    balances: Mapping[str, int], transfers: Iterable[Transfer]
) -> dict[str, int]:
    """Balances after the transfers are made. Settled means all zeros."""
    result = dict(balances)
    for t in transfers:
        result[t.debtor] = result.get(t.debtor, 0) + t.amount
        result[t.creditor] = result.get(t.creditor, 0) - t.amount
    return result


def _greedy(balances: Mapping[str, int]) -> list[Transfer]:
    # Max-heaps via negation; names break ties so output is deterministic.
    creditors = [(-v, name) for name, v in balances.items() if v > 0]
    debtors = [(v, name) for name, v in balances.items() if v < 0]
    heapq.heapify(creditors)
    heapq.heapify(debtors)

    transfers: list[Transfer] = []
    while creditors and debtors:
        neg_credit, creditor = heapq.heappop(creditors)
        debt, debtor = heapq.heappop(debtors)
        amount = min(-neg_credit, -debt)
        transfers.append(Transfer(debtor, creditor, amount))
        if -neg_credit > amount:
            heapq.heappush(creditors, (neg_credit + amount, creditor))
        if -debt > amount:
            heapq.heappush(debtors, (debt + amount, debtor))
    return transfers


def _exact(balances: Mapping[str, int]) -> list[Transfer]:
    names = sorted(balances)
    values = [balances[name] for name in names]
    n = len(names)
    if n == 0:
        return []

    size = 1 << n
    full = size - 1

    # subset_sum[mask] = sum of balances of people in mask.
    subset_sum = [0] * size
    for mask in range(1, size):
        low = mask & -mask
        subset_sum[mask] = subset_sum[mask ^ low] + values[low.bit_length() - 1]

    # groups[mask] = max zero-sum groups a chain of subsets ending at mask
    # can be cut into; via[mask] = the person removed to reach the best parent.
    groups = [0] * size
    via = [0] * size
    for mask in range(1, size):
        best, best_bit = -1, 0
        rest = mask
        while rest:
            bit = rest & -rest
            if groups[mask ^ bit] > best:
                best, best_bit = groups[mask ^ bit], bit
            rest ^= bit
        groups[mask] = best + (subset_sum[mask] == 0)
        via[mask] = best_bit

    # Walk the optimal chain back from everyone to no-one; every zero-sum
    # mask on it is a cut point, and the slices between cuts are the groups.
    cuts = []
    mask = full
    while mask:
        if subset_sum[mask] == 0:
            cuts.append(mask)
        mask ^= via[mask]
    cuts.append(0)

    transfers: list[Transfer] = []
    for outer, inner in zip(cuts, cuts[1:]):
        group = outer ^ inner
        members = {names[i]: values[i] for i in range(n) if group >> i & 1}
        transfers.extend(_greedy(members))  # k members -> at most k-1 transfers
    return transfers
