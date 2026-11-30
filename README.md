# settleup

**Settle shared expenses with the fewest possible bank transfers.**

**[Try it in your browser →](https://srvnt.github.io/settleup/)**

After a trip or a month of sharing a flat, everyone has paid for different things and split them in different ways. Working out who owes whom is tedious, and the obvious answer ("everyone pays back whoever paid") produces a tangle of small transfers. `settleup` reads a CSV of expenses and finds the **provably minimal** set of transfers that makes everyone even.

```
$ settleup examples/flat_share.csv
4 expenses, 370.00 EUR in total

Balances
  Aino   +120.00  is owed
  Ben     -90.00  owes
  Chloe   -80.00  owes
  Dev     +90.00  is owed
  Emil    -40.00  owes

Transfers (exact)
  Ben   -> Dev      90.00 EUR
  Chloe -> Aino     80.00 EUR
  Emil  -> Aino     40.00 EUR

3 transfer(s) settle everything, instead of 7 if everyone repaid each payer directly.
```

Zero dependencies, Python 3.10+, 31 tests.

## Web version

[`web/`](web/) is a browser version of the same tool. You edit expenses in a table and the settlement updates as you type. It shows the zero-sum groups the exact solver found, compares the two algorithms, and charts each person's balance. The calculator runs entirely in the browser; signing in lets you save trips through the API.

The page is split into [`index.html`](web/index.html) (markup), [`styles.css`](web/styles.css) and [`app.js`](web/app.js) (UI, sign-in and saved trips). The engine ([`web/settleup.js`](web/settleup.js)) is a port of the Python package. It was cross-checked against the Python version on 800 random settlements, and every transfer matched. To run it locally:

```bash
python3 -m http.server 8000 --directory web
```

It's deployed to [srvnt.github.io/settleup](https://srvnt.github.io/settleup/) by `.github/workflows/pages.yml` on every push that changes `web/`.

---

## Backend API

[`api/`](api/) is a Spring Boot 4.2 / Java 27 REST API for saving trips. It uses PostgreSQL with Flyway migrations, verifies JWT logins as an OAuth2 resource server, and makes sure users can only see their own trips. It has 44 tests, including integration tests against a real Postgres in Testcontainers. See [api/README.md](api/README.md).

## Quick start

```bash
pip install .
settleup examples/ski_trip.csv
settleup examples/ski_trip.csv --format json      # machine-readable output
settleup examples/ski_trip.csv --strategy greedy  # fast heuristic instead of exact
```

Or run it without installing:

```bash
PYTHONPATH=src python -m settleup examples/ski_trip.csv
```

## Input format

A CSV with a header row. Column names are case-insensitive and extra columns (such as `date`) are ignored.

| column          | example                     | notes                                   |
|-----------------|-----------------------------|-----------------------------------------|
| `description`   | `Dinner at the lodge`       | free text                               |
| `paid_by`       | `Ben`                       | who paid                                |
| `amount`        | `318.60`                    | `.` as decimal point, at most 2 decimals |
| `split_between` | see below                   | `;`-separated participants              |

`split_between` supports three kinds of split:

| style      | example                         | meaning                                  |
|------------|---------------------------------|------------------------------------------|
| equal      | `Aino;Ben;Chloe`                | split evenly                             |
| weighted   | `Aino;Ben*2;Fatima*2`           | Ben and Fatima pay two shares each       |
| exact      | `Aino=104.00;Ben=104.00`        | fixed amounts, must add up to `amount`   |

## How it works

### 1. Money is integer cents

Amounts are parsed with `Decimal` and stored as integer cents. Floats are never used, so the ledger can't drift (`0.1 + 0.2 != 0.3`).

When a bill doesn't divide evenly (10.00 € between three people), the **largest-remainder method** hands out the leftover cents. Shares always add up exactly to the bill, nobody is ever more than one cent from their fair share, and the result is deterministic.

### 2. Expenses become net balances

Each person ends up with one number: what they paid minus what they owe. Positive means they are owed money. The balances always sum to zero.

### 3. Fewest transfers: the actual problem

The key observation: **a group of *k* people whose balances sum to zero can always be settled in *k − 1* transfers, and never fewer.** So if the *n* people with non-zero balances can be split into *g* separate zero-sum groups, the minimum is *n − g* transfers.

Minimising transfers is therefore the same as **finding as many disjoint zero-sum groups as possible**. That problem is NP-hard (it contains subset-sum), so there's no shortcut that always works. `settleup` offers two strategies:

| strategy | algorithm | guarantee | cost |
|---|---|---|---|
| `exact`  | Dynamic programming over all 2ⁿ subsets of people | provably minimal | O(2ⁿ · n), about 0.05 s for 16 people |
| `greedy` | Repeatedly match the largest creditor with the largest debtor | at most *n − 1* transfers | O(n log n) |
| `auto` (default) | `exact` up to 16 people, otherwise `greedy` | | |

**Why not just use greedy?** Because it misses structure. In `examples/flat_share.csv`, Ben owes exactly what Dev is owed, so they form a pair. Greedy doesn't see that: it sends Ben's money to Aino (the biggest creditor) and needs **4** transfers. The exact solver finds the groups {Ben, Dev} and {Aino, Chloe, Emil} and needs **3**.

```bash
settleup examples/flat_share.csv --strategy greedy   # 4 transfers
settleup examples/flat_share.csv --strategy exact    # 3 transfers
```

The DP (`src/settleup/optimizer.py`) computes the sum of every subset of people, then for each subset the best number of zero-sum groups along a chain of subsets ending there. Walking that chain backwards gives the groups, and each group is settled with *k − 1* transfers.

### 4. Errors you can act on

Real expense sheets are messy. Bad input stops the program with exit code `2` and a message that points to the exact line:

```
error: trip.csv:7: amount '12.345' has more than 2 decimal places
error: trip.csv:4: exact shares add up to 900 cents, expected 1000 cents
error: trip.csv:9: 'aino' looks like a typo of 'Aino' (names are case-sensitive)
error: trip.csv:3: cannot mix exact amounts (Name=12.00) with equal/weighted shares in one row
```

Ambiguous input like `12,50` (a decimal comma, or twelve hundred and fifty?) is rejected rather than guessed.

## Testing

```bash
PYTHONPATH=src python -m unittest discover -s tests -t . -v
```

The test suite covers more than hand-picked examples:

- **Exact solver against an independent brute force.** For 300 random inputs, the result is checked against a reference that tries every possible partition of people.
- **Properties on larger random inputs.** Every solution really settles all balances, exact is never worse than greedy, greedy stays within *n − 1* transfers, and money only ever flows from debtors to creditors.
- **Rounding.** 500 random splits always add up to the cent and stay within one cent of fair.
- **Determinism.** Reordering the input never changes the output.
- **Parser errors.** Each class of bad input produces the right message on the right line.
- **CLI end to end.** Table and JSON output, exit codes, missing files.

CI (`.github/workflows/ci.yml`) runs the Python suite on Python 3.10 through 3.14, and the API's `./mvnw verify` on Java 27.

## Project layout

```
src/settleup/
  money.py      parsing and formatting integer-cent amounts
  ledger.py     Expense model, fair splitting, net balances
  optimizer.py  exact (bitmask DP) and greedy settlement
  parser.py     CSV reader with line-accurate errors
  cli.py        command-line interface
tests/          unit, property-based and end-to-end tests
examples/       sample expense sheets
```

## Design decisions

- **No dependencies.** Anyone can clone and run it, and the CLI is easy to drop into another tool.
- **Pure core, thin I/O.** `ledger` and `optimizer` know nothing about files or terminals, so they're trivial to test and reusable (for example behind a web API).
- **Deterministic output.** Names are sorted and ties are broken explicitly, so the same input always gives the same transfers. That matters when people compare results.
- **Fail loudly on ambiguity.** A wrong settlement costs real money and goodwill, so a clear error beats a silent guess every time.
