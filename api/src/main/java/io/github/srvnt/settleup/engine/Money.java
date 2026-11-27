package io.github.srvnt.settleup.engine;

import java.util.regex.Pattern;

/**
 * Money as whole cents in a {@code long}. Never {@code double}: binary floating
 * point cannot represent 0.10 exactly and a ledger would slowly drift.
 */
public final class Money {

    private static final Pattern AMOUNT = Pattern.compile("(\\d*)(?:\\.(\\d*))?");
    private static final Pattern NEGATIVE = Pattern.compile("-\\s*\\d.*");
    private static final int MAX_WHOLE_DIGITS = 11;

    private Money() {
    }

    /** Parses a non-negative amount such as {@code "12.50"} into cents. */
    public static long parse(String text) {
        String raw = text == null ? "" : text.strip();
        if (raw.contains(",")) {
            throw new InvalidInputException("'%s' contains a comma; use '.' as the decimal point".formatted(text));
        }
        if (NEGATIVE.matcher(raw).matches()) {
            throw new InvalidInputException("'%s' is negative; amounts must be zero or more".formatted(text));
        }
        var match = AMOUNT.matcher(raw);
        if (raw.isEmpty() || !match.matches() || (match.group(1).isEmpty() && isEmpty(match.group(2)))) {
            throw new InvalidInputException("'%s' is not a valid amount".formatted(text));
        }
        String whole = match.group(1).isEmpty() ? "0" : match.group(1);
        String frac = match.group(2) == null ? "" : match.group(2);
        if (frac.length() > 2) {
            throw new InvalidInputException("'%s' has more than 2 decimal places".formatted(text));
        }
        if (whole.replaceFirst("^0+", "").length() > MAX_WHOLE_DIGITS) {
            throw new InvalidInputException("'%s' is too large".formatted(text));
        }
        return Long.parseLong(whole) * 100 + Long.parseLong((frac + "00").substring(0, 2));
    }

    /** Machine-readable form without thousands separators, e.g. {@code -1234.50}. */
    public static String format(long cents) {
        String sign = cents < 0 ? "-" : "";
        long abs = Math.abs(cents);
        return "%s%d.%02d".formatted(sign, abs / 100, abs % 100);
    }

    private static boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }
}
