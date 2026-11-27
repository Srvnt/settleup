import io
import unittest

from settleup.parser import ParseError, parse_expenses

HEADER = "description,paid_by,amount,split_between\n"


def parse(body, header=HEADER):
    return parse_expenses(io.StringIO(header + body), source="test.csv")


class ParserTest(unittest.TestCase):
    def test_equal_weighted_and_exact_splits(self):
        expenses = parse(
            "Dinner,Aino,30.00,Aino;Ben;Chloe\n"
            "Hotel,Ben,90.00,Aino*2;Ben\n"
            "Taxi,Chloe,25.00,Aino=5.00;Chloe=20.00\n"
        )
        self.assertEqual([dict(e.shares) for e in expenses], [
            {"Aino": 1000, "Ben": 1000, "Chloe": 1000},
            {"Aino": 6000, "Ben": 3000},
            {"Aino": 500, "Chloe": 2000},
        ])

    def test_header_is_case_insensitive_and_extra_columns_ignored(self):
        expenses = parse("2026-01-01,Lunch,A,10,A;B\n",
                         header="Date,Description,Paid_By,Amount,Split_Between\n")
        self.assertEqual(expenses[0].amount, 1000)

    def test_quoted_fields(self):
        expenses = parse('"Dinner, drinks",A,10,"A; B"\n')
        self.assertEqual(expenses[0].description, "Dinner, drinks")

    def test_errors_report_the_line(self):
        cases = [
            ("ok,A,10,A;B\nbad,A,1.234,A;B\n", 3, "more than 2 decimal places"),
            ("x,,10,A\n", 2, "'paid_by' is empty"),
            ("x,A,10,A;A\n", 2, "listed twice"),
            ("x,A,10,A=4.00;B=5.00\n", 2, "add up to 900 cents"),
            ("x,A,10,A=5.00;B\n", 2, "cannot mix"),
            ("x,A,10,A*0;B\n", 2, "positive whole number"),
            ("x,A,10,A;B\ny,a,10,A;B\n", 3, "typo of 'A'"),
        ]
        for body, line, fragment in cases:
            with self.subTest(body=body):
                with self.assertRaises(ParseError) as ctx:
                    parse(body)
                self.assertEqual(ctx.exception.line, line)
                self.assertIn(fragment, ctx.exception.message)
                self.assertTrue(str(ctx.exception).startswith(f"test.csv:{line}: "))

    def test_missing_columns_and_empty_files(self):
        with self.assertRaisesRegex(ParseError, "missing column.*split_between"):
            parse("", header="description,paid_by,amount\n")
        with self.assertRaisesRegex(ParseError, "file is empty"):
            parse("", header="")
        with self.assertRaisesRegex(ParseError, "no expenses"):
            parse("")


if __name__ == "__main__":
    unittest.main()
