"""Reading expenses from CSV, with errors that point at the exact line.

Expected columns (header row required, extra columns are ignored)::

    description,paid_by,amount,split_between

``split_between`` is a ``;``-separated list of participants:

* ``Alice;Bob;Carol``          - equal split
* ``Alice*2;Bob;Carol``        - weighted (Alice pays two shares)
* ``Alice=30.00;Bob=12.50``    - exact amounts, must add up to ``amount``
"""

from __future__ import annotations

import csv
from collections.abc import Iterable
from pathlib import Path
from typing import TextIO

from settleup.ledger import Expense, split_exact, split_weighted
from settleup.money import parse_amount

REQUIRED_COLUMNS = ("description", "paid_by", "amount", "split_between")


class ParseError(ValueError):
    def __init__(self, source: str, line: int, message: str) -> None:
        super().__init__(f"{source}:{line}: {message}")
        self.source = source
        self.line = line
        self.message = message


def load_expenses(path: str | Path) -> list[Expense]:
    path = Path(path)
    with path.open(newline="", encoding="utf-8-sig") as handle:
        return parse_expenses(handle, source=str(path))


def parse_expenses(stream: TextIO | Iterable[str], source: str = "<input>") -> list[Expense]:
    reader = csv.DictReader(stream)
    header = [name.strip().lower() for name in reader.fieldnames or []]
    if not header:
        raise ParseError(source, 1, "file is empty; expected a header row")
    missing = [col for col in REQUIRED_COLUMNS if col not in header]
    if missing:
        raise ParseError(source, 1, f"missing column(s): {', '.join(missing)}")
    reader.fieldnames = header

    expenses: list[Expense] = []
    spellings: dict[str, str] = {}  # casefolded name -> first spelling seen
    for row in reader:
        line = reader.line_num
        try:
            expense = _parse_row(row)
        except ValueError as exc:
            raise ParseError(source, line, str(exc)) from None
        for name in (expense.paid_by, *expense.shares):
            known = spellings.setdefault(name.casefold(), name)
            if known != name:
                raise ParseError(
                    source, line,
                    f"'{name}' looks like a typo of '{known}' (names are case-sensitive)",
                )
        expenses.append(expense)

    if not expenses:
        raise ParseError(source, 1, "no expenses found below the header")
    return expenses


def _field(row: dict[str, str | None], column: str) -> str:
    value = (row.get(column) or "").strip()
    if not value:
        raise ValueError(f"'{column}' is empty")
    return value


def _parse_row(row: dict[str, str | None]) -> Expense:
    description = _field(row, "description")
    paid_by = _field(row, "paid_by")
    try:
        amount = parse_amount(_field(row, "amount"))
    except ValueError as exc:
        raise ValueError(f"amount {exc}") from None
    shares = _parse_split(_field(row, "split_between"), amount)
    return Expense(description=description, paid_by=paid_by, amount=amount, shares=shares)


def _parse_split(spec: str, amount: int) -> dict[str, int]:
    items = [item.strip() for item in spec.split(";") if item.strip()]
    if not items:
        raise ValueError("'split_between' lists no participants")

    exact: dict[str, int] = {}
    weights: dict[str, int] = {}
    for item in items:
        if "=" in item:
            name, _, value = (part.strip() for part in item.partition("="))
            try:
                exact[_check_name(name, exact, weights)] = parse_amount(value)
            except ValueError as exc:
                raise ValueError(f"share for '{name}': {exc}") from None
        elif "*" in item:
            name, _, value = (part.strip() for part in item.partition("*"))
            if not value.isdigit() or int(value) == 0:
                raise ValueError(f"weight for '{name}' must be a positive whole number, got '{value}'")
            weights[_check_name(name, exact, weights)] = int(value)
        else:
            weights[_check_name(item, exact, weights)] = 1

    if exact and weights:
        raise ValueError("cannot mix exact amounts (Name=12.00) with equal/weighted shares in one row")
    if exact:
        return split_exact(amount, exact)
    return split_weighted(amount, weights)


def _check_name(name: str, *seen: dict[str, int]) -> str:
    if not name:
        raise ValueError("participant name is empty")
    if any(name in group for group in seen):
        raise ValueError(f"'{name}' is listed twice")
    return name
