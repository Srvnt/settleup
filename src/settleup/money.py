"""Money handling.

All amounts are stored as integer cents. Floats are never used for money:
``0.1 + 0.2 != 0.3`` is exactly the kind of bug that makes a ledger drift
by a cent and never balance again.
"""

from decimal import Decimal, InvalidOperation


def parse_amount(text: str) -> int:
    """Parse a non-negative decimal string such as ``"12.50"`` into cents.

    Raises ``ValueError`` with a human-readable message on bad input.
    """
    raw = text.strip()
    if "," in raw:
        # "1,234" means 1234 in some locales and 1.234 in others; refuse to guess.
        raise ValueError(f"'{text}' contains a comma; use '.' as the decimal point")
    try:
        value = Decimal(raw)
    except InvalidOperation:
        raise ValueError(f"'{text}' is not a valid amount") from None
    if not value.is_finite():
        raise ValueError(f"'{text}' is not a valid amount")
    exponent = value.as_tuple().exponent
    if isinstance(exponent, int) and exponent < -2:
        raise ValueError(f"'{text}' has more than 2 decimal places")
    if value < 0:
        raise ValueError(f"'{text}' is negative; amounts must be zero or more")
    return int(value * 100)


def format_cents(cents: int, *, signed: bool = False) -> str:
    """Format cents as ``1,234.50``. With ``signed=True`` positives get a ``+``."""
    sign = "-" if cents < 0 else ("+" if signed and cents > 0 else "")
    whole, frac = divmod(abs(cents), 100)
    return f"{sign}{whole:,}.{frac:02d}"


def cents_to_str(cents: int) -> str:
    """Machine-readable form (no thousands separator), e.g. ``-1234.50``."""
    sign = "-" if cents < 0 else ""
    whole, frac = divmod(abs(cents), 100)
    return f"{sign}{whole}.{frac:02d}"
