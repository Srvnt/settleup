import unittest

from settleup.money import cents_to_str, format_cents, parse_amount


class ParseAmountTest(unittest.TestCase):
    def test_valid_amounts(self):
        cases = {"12.50": 1250, "0": 0, "7": 700, " 3.1 ": 310, "1000000.01": 100000001}
        for text, cents in cases.items():
            with self.subTest(text=text):
                self.assertEqual(parse_amount(text), cents)

    def test_rejects_bad_input(self):
        for text, fragment in {
            "abc": "not a valid amount",
            "": "not a valid amount",
            "NaN": "not a valid amount",
            "1.005": "more than 2 decimal places",
            "-5": "negative",
            "12,50": "comma",
        }.items():
            with self.subTest(text=text), self.assertRaisesRegex(ValueError, fragment):
                parse_amount(text)

    def test_no_float_drift(self):
        self.assertEqual(parse_amount("0.1") + parse_amount("0.2"), parse_amount("0.3"))


class FormatTest(unittest.TestCase):
    def test_format_cents(self):
        self.assertEqual(format_cents(123450), "1,234.50")
        self.assertEqual(format_cents(-5), "-0.05")
        self.assertEqual(format_cents(100, signed=True), "+1.00")
        self.assertEqual(format_cents(0, signed=True), "0.00")

    def test_cents_to_str(self):
        self.assertEqual(cents_to_str(-123450), "-1234.50")


if __name__ == "__main__":
    unittest.main()
