"""Command-line interface: ``settleup expenses.csv``."""

from __future__ import annotations

import argparse
import json
import sys
from collections.abc import Sequence

from settleup import __version__
from settleup.ledger import compute_balances, count_pairwise_debts
from settleup.money import cents_to_str, format_cents
from settleup.optimizer import STRATEGIES, resolve_strategy, settle
from settleup.parser import ParseError, load_expenses

EXIT_OK, EXIT_INPUT_ERROR = 0, 2


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="settleup",
        description="Settle shared expenses with the fewest possible transfers.",
    )
    parser.add_argument("csv", help="CSV file of expenses (see README for the format)")
    parser.add_argument("-s", "--strategy", choices=STRATEGIES, default="auto",
                        help="exact = provably minimal, greedy = fast; auto picks (default)")
    parser.add_argument("-f", "--format", choices=("table", "json"), default="table",
                        help="output format (default: table)")
    parser.add_argument("-c", "--currency", default="EUR", help="currency label (default: EUR)")
    parser.add_argument("--version", action="version", version=f"%(prog)s {__version__}")
    return parser


def main(argv: Sequence[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    try:
        expenses = load_expenses(args.csv)
    except ParseError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return EXIT_INPUT_ERROR
    except OSError as exc:
        print(f"error: cannot read {args.csv}: {exc.strerror}", file=sys.stderr)
        return EXIT_INPUT_ERROR

    balances = compute_balances(expenses)
    transfers = settle(balances, args.strategy)
    used = resolve_strategy(balances, args.strategy)
    naive = count_pairwise_debts(expenses)

    if args.format == "json":
        print(json.dumps({
            "currency": args.currency,
            "strategy": used,
            "total_spent": cents_to_str(sum(e.amount for e in expenses)),
            "balances": {name: cents_to_str(v) for name, v in balances.items()},
            "transfers": [
                {"from": t.debtor, "to": t.creditor, "amount": cents_to_str(t.amount)}
                for t in transfers
            ],
            "naive_transfer_count": naive,
        }, indent=2, ensure_ascii=False))
        return EXIT_OK

    total = sum(e.amount for e in expenses)
    width = max(len(name) for name in balances)
    amounts = [format_cents(v, signed=True) for v in balances.values()]
    num_width = max(len(a) for a in amounts)

    print(f"{len(expenses)} expenses, {format_cents(total)} {args.currency} in total\n")
    print("Balances")
    for (name, value), text in zip(balances.items(), amounts):
        status = "is owed" if value > 0 else "owes" if value < 0 else "settled"
        print(f"  {name:<{width}}  {text:>{num_width}}  {status}")

    print(f"\nTransfers ({used})")
    if not transfers:
        print("  Nothing to do - everyone is already even.")
    for t in transfers:
        print(f"  {t.debtor:<{width}} -> {t.creditor:<{width}}  "
              f"{format_cents(t.amount):>{num_width}} {args.currency}")

    saved = naive - len(transfers)
    summary = f"\n{len(transfers)} transfer(s) settle everything"
    if saved > 0:
        summary += f", instead of {naive} if everyone repaid each payer directly"
    print(summary + ".")
    return EXIT_OK


if __name__ == "__main__":  # pragma: no cover
    sys.exit(main())
