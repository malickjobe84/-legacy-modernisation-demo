package intcalc;

import java.math.BigDecimal;

/** Builds input records for the rule tests. Independent of the main code's own encoder. */
final class TestRecords {
    private static final String POS = "{ABCDEFGHI";
    private static final String NEG = "}JKLMNOPQR";

    private TestRecords() {
    }

    /** PIC S9(intDigits)V99 with trailing overpunch. */
    static String zoned(String value, int intDigits) {
        BigDecimal v = new BigDecimal(value);
        String digits = v.abs().movePointRight(2).toBigIntegerExact().toString();
        digits = "0".repeat(intDigits + 2 - digits.length()) + digits;
        String table = v.signum() < 0 ? NEG : POS;
        return digits.substring(0, digits.length() - 1) + table.charAt(digits.charAt(digits.length() - 1) - '0');
    }

    /** Decodes a PIC S9(n)V99 field written by the program. */
    static BigDecimal amount(String zoned) {
        char last = zoned.charAt(zoned.length() - 1);
        int neg = NEG.indexOf(last);
        int pos = POS.indexOf(last);
        int digit = neg >= 0 ? neg : pos >= 0 ? pos : last - '0';
        BigDecimal v = new BigDecimal(zoned.substring(0, zoned.length() - 1) + digit).movePointLeft(2);
        return neg >= 0 ? v.negate() : v;
    }

    static String acctId(long id) {
        return String.format("%011d", id);
    }

    static String account(long id, String group, String bal, String cycCredit, String cycDebit) {
        return account(id, "Y", group, bal, cycCredit, cycDebit, "2030-01-01");
    }

    static String account(long id, String status, String group, String bal, String cycCredit,
                          String cycDebit, String expiry) {
        String rec = acctId(id) + status + zoned(bal, 10) + zoned("5000.00", 10) + zoned("1500.00", 10)
                + "2020-01-01" + expiry + "2025-01-01" + zoned(cycCredit, 10) + zoned(cycDebit, 10)
                + pad("12345", 10) + pad(group, 10);
        return pad(rec, 300);
    }

    static String xref(String cardNum, long acctId) {
        return cardNum + String.format("%09d", acctId) + acctId(acctId);
    }

    static String xref(long acctId) {
        return xref(String.format("%016d", 9999000000000000L + acctId), acctId);
    }

    static String tcatbal(long acctId, String typeCd, int catCd, String balance) {
        return acctId(acctId) + typeCd + String.format("%04d", catCd) + zoned(balance, 9) + "0".repeat(22);
    }

    static String discgrp(String group, String typeCd, int catCd, String rate) {
        return pad(group, 10) + typeCd + String.format("%04d", catCd) + zoned(rate, 4) + "0".repeat(28);
    }

    static String pad(String s, int n) {
        return s + " ".repeat(n - s.length());
    }
}
