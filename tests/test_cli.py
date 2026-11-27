import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path

from settleup.cli import EXIT_INPUT_ERROR, EXIT_OK, main

EXAMPLES = Path(__file__).resolve().parent.parent / "examples"


def run(*args):
    out, err = io.StringIO(), io.StringIO()
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        code = main(list(args))
    return code, out.getvalue(), err.getvalue()


class CliTest(unittest.TestCase):
    def test_table_output(self):
        code, out, _ = run(str(EXAMPLES / "flat_share.csv"))
        self.assertEqual(code, EXIT_OK)
        self.assertIn("Ben   -> Dev      90.00 EUR", out)
        self.assertIn("3 transfer(s) settle everything, instead of 7", out)

    def test_json_output(self):
        code, out, _ = run(str(EXAMPLES / "flat_share.csv"), "--format", "json", "-s", "greedy")
        self.assertEqual(code, EXIT_OK)
        data = json.loads(out)
        self.assertEqual(data["strategy"], "greedy")
        self.assertEqual(len(data["transfers"]), 4)
        self.assertEqual(data["balances"]["Aino"], "120.00")

    def test_every_example_runs(self):
        for path in EXAMPLES.glob("*.csv"):
            with self.subTest(path=path.name):
                self.assertEqual(run(str(path))[0], EXIT_OK)

    def test_bad_input_gives_clean_error(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "bad.csv"
            path.write_text("description,paid_by,amount,split_between\nx,A,ten,A;B\n")
            code, out, err = run(str(path))
        self.assertEqual(code, EXIT_INPUT_ERROR)
        self.assertEqual(out, "")
        self.assertIn("bad.csv:2: amount 'ten' is not a valid amount", err)

    def test_missing_file(self):
        code, _, err = run("does-not-exist.csv")
        self.assertEqual(code, EXIT_INPUT_ERROR)
        self.assertIn("cannot read does-not-exist.csv", err)


if __name__ == "__main__":
    unittest.main()
