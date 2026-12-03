package intcalc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Signed zoned decimal with trailing overpunch, as in the sample ASCII files. */
class ZonedTest {
    @ParameterizedTest(name = "{0} <-> {1}")
    @CsvSource({
            "0.00, 0000000000{", "0.01, 0000000000A", "15.00, 0000000150{", "1.19, 0000000011I",
            "-0.01, 0000000000J", "-1.66, 0000000016O", "-15.43, 0000000154L", "-20.83, 0000000208L",
            "999999999.99, 9999999999I", "-999999999.99, 9999999999R"})
    void parsesAndFormatsOverpunch(String value, String zoned) {
        assertEquals(new BigDecimal(value), Zoned.parse(zoned, 2));
        assertEquals(zoned, Zoned.format(new BigDecimal(value), 9, 2));
    }

    @Test
    void unsignedLastDigitIsPositive() {
        assertEquals(new BigDecimal("12.34"), Zoned.parse("00000001234", 2));
    }

    @Test
    void negativeZeroInputReadsAsZero() {
        assertEquals(0, Zoned.parse("0000000000}", 2).signum());
    }

    @Test
    void rejectsNonNumericData() {
        assertThrows(IllegalArgumentException.class, () -> Zoned.parse("00000000 0{", 2));
        assertThrows(IllegalArgumentException.class, () -> Zoned.parse("0000000000X", 2));
    }

    @Test
    void storeCutsOffDecimalsAndLeadingDigits() {
        assertEquals(new BigDecimal("14.99"), Zoned.fit(new BigDecimal("10000000014.99"), 10, 2));
        assertEquals(new BigDecimal("-4.16"), Zoned.fit(new BigDecimal("-4.166625"), 9, 2));
        assertEquals(new BigDecimal("0.00"), Zoned.fit(new BigDecimal("1000000000.00"), 9, 2));
    }
}
