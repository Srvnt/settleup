"""Generate settlement fixtures from the Python engine (the reference).

The Java API's tests load this file and require identical transfers, so the
three implementations (Python, JavaScript, Java) can't silently diverge.

    python3 tools/generate_fixtures.py
"""

import json
import random
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "src"))

from settleup.optimizer import settle  # noqa: E402

NAMES = ["Aino", "Ben", "bob", "Zoë", "Ölli", "Chloe", "dev", "Emil"]
OUT = ROOT / "api/src/test/resources/settlement-fixtures.json"


def main() -> None:
    rng = random.Random(2026)
    cases = []
    for _ in range(300):
        n = rng.randint(1, 14)
        values = [rng.randint(-30, 30) * rng.choice([1, 7, 100]) for _ in range(n - 1)]
        values.append(-sum(values))
        balances = {f"{rng.choice(NAMES)}{i}": v for i, v in enumerate(values)}
        case = {"balances": balances}
        for strategy in ("exact", "greedy"):
            case[strategy] = [[t.debtor, t.creditor, t.amount] for t in settle(balances, strategy)]
        cases.append(case)
    OUT.write_text(json.dumps(cases, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    print(f"wrote {len(cases)} cases to {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
