package intcalc;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/**
 * Numbers stored as COBOL signed zoned decimal ({@code PIC S9(n)V99}), with the sign
 * over-punched on the last digit: '{' and 'A'-'I' are +0..+9, '}' and 'J'-'R' are -0..-9.
 */
final class Zoned {
    private static final String POSITIVE = "{ABCDEFGHI";
    private static final String NEGATIVE = "}JKLMNOPQR";

    private Zoned() {
    }

    // Replaces reading a PIC S9(n)V9(scale) DISPLAY field (an unsigned last digit counts as positive).
    static BigDecimal parse(String text, int scale) {
        char last = text.charAt(text.length() - 1);
        int digit;
        boolean negative = false;
        if (last >= '0' && last <= '9') {
            digit = last - '0';
        } else if (POSITIVE.indexOf(last) >= 0) {
            digit = POSITIVE.indexOf(last);
        } else if (NEGATIVE.indexOf(last) >= 0) {
            digit = NEGATIVE.indexOf(last);
            negative = true;
        } else {
            throw new IllegalArgumentException("not a signed zoned decimal: [" + text + "]");
        }
        String digits = text.substring(0, text.length() - 1) + digit;
        if (!digits.chars().allMatch(c -> c >= '0' && c <= '9')) {
            throw new IllegalArgumentException("not a signed zoned decimal: [" + text + "]");
        }
        BigDecimal value = new BigDecimal(new BigInteger(digits), scale);
        return negative ? value.negate() : value;
    }

    // Replaces writing a PIC S9(intDigits)V9(scale) DISPLAY field.
    static String format(BigDecimal value, int intDigits, int scale) {
        BigDecimal fitted = fit(value, intDigits, scale);
        String digits = fitted.abs().unscaledValue().toString();
        digits = "0".repeat(intDigits + scale - digits.length()) + digits;
        int lastDigit = digits.charAt(digits.length() - 1) - '0';
        char sign = (fitted.signum() < 0 ? NEGATIVE : POSITIVE).charAt(lastDigit);
        return digits.substring(0, digits.length() - 1) + sign;
    }

    // Replaces a store with no ROUNDED and no ON SIZE ERROR: decimals cut off toward zero, leading digits lost.
    static BigDecimal fit(BigDecimal value, int intDigits, int scale) {
        return value.setScale(scale, RoundingMode.DOWN)
                .remainder(BigDecimal.TEN.pow(intDigits))
                .setScale(scale, RoundingMode.UNNECESSARY);
    }
}
