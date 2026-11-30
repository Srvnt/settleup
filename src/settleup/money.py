from decimal import Decimal, InvalidOperation


def parse_amount(text: str) -> int:
    raw = text.strip()
    if "," in raw:
        raise ValueError(f"'{text}' contains a comma; use '.' as the decimal point")
    try:
        value = Decimal(raw)
    except InvalidOperation:
        value = None
    if value is None or not value.is_finite():
        raise ValueError(f"'{text}' is not a valid amount")
    if value.as_tuple().exponent < -2:
        raise ValueError(f"'{text}' has more than 2 decimal places")
    if value < 0:
        raise ValueError(f"'{text}' is negative; amounts must be zero or more")
    return int(value * 100)


def format_cents(cents: int, *, signed: bool = False, grouped: bool = True) -> str:
    sign = "-" if cents < 0 else "+" if signed and cents > 0 else ""
    whole, frac = divmod(abs(cents), 100)
    return f"{sign}{whole:,}.{frac:02d}" if grouped else f"{sign}{whole}.{frac:02d}"


def cents_to_str(cents: int) -> str:
    return format_cents(cents, grouped=False)
