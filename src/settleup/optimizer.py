from __future__ import annotations

import heapq
from collections.abc import Iterable, Mapping
from dataclasses import dataclass

EXACT_LIMIT = 16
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


def resolve_strategy(
    balances: Mapping[str, int], strategy: str, exact_limit: int = EXACT_LIMIT
) -> str:
    if strategy not in STRATEGIES:
        raise ValueError(f"unknown strategy {strategy!r}; choose from {STRATEGIES}")
    if strategy != "auto":
        return strategy
    nonzero = sum(1 for value in balances.values() if value)
    return "exact" if nonzero <= exact_limit else "greedy"


def settle(
    balances: Mapping[str, int],
    strategy: str = "auto",
    *,
    exact_limit: int = EXACT_LIMIT,
) -> list[Transfer]:
    used = resolve_strategy(balances, strategy, exact_limit)
    total = sum(balances.values())
    if total != 0:
        raise ValueError(f"balances must sum to zero, got {total} cents")
    nonzero = {name: value for name, value in balances.items() if value}
    solver = _exact if used == "exact" else _greedy
    return sorted(solver(nonzero))


def apply_transfers(balances: Mapping[str, int], transfers: Iterable[Transfer]) -> dict[str, int]:
    result = dict(balances)
    for t in transfers:
        result[t.debtor] = result.get(t.debtor, 0) + t.amount
        result[t.creditor] = result.get(t.creditor, 0) - t.amount
    return result


def _greedy(balances: Mapping[str, int]) -> list[Transfer]:
    creditors = [(-v, name) for name, v in balances.items() if v > 0]
    debtors = [(v, name) for name, v in balances.items() if v < 0]
    heapq.heapify(creditors)
    heapq.heapify(debtors)

    transfers = []
    while creditors and debtors:
        credit, creditor = heapq.heappop(creditors)
        debt, debtor = heapq.heappop(debtors)
        amount = min(-credit, -debt)
        transfers.append(Transfer(debtor, creditor, amount))
        if -credit > amount:
            heapq.heappush(creditors, (credit + amount, creditor))
        if -debt > amount:
            heapq.heappush(debtors, (debt + amount, debtor))
    return transfers


def _exact(balances: Mapping[str, int]) -> list[Transfer]:
    names = sorted(balances)
    values = [balances[name] for name in names]
    size = 1 << len(names)

    subset_sum = [0] * size
    for mask in range(1, size):
        low = mask & -mask
        subset_sum[mask] = subset_sum[mask ^ low] + values[low.bit_length() - 1]

    groups = [0] * size
    via = [0] * size
    for mask in range(1, size):
        bits = [1 << i for i in range(len(names)) if mask >> i & 1]
        via[mask] = max(bits, key=lambda bit: (groups[mask ^ bit], -bit))
        groups[mask] = groups[mask ^ via[mask]] + (subset_sum[mask] == 0)

    cuts = []
    mask = size - 1
    while mask:
        if subset_sum[mask] == 0:
            cuts.append(mask)
        mask ^= via[mask]
    cuts.append(0)

    transfers = []
    for outer, inner in zip(cuts, cuts[1:]):
        group = outer ^ inner
        transfers += _greedy({names[i]: values[i] for i in range(len(names)) if group >> i & 1})
    return transfers
