package intcalc;

/** Card cross-reference: copybook CVACT03Y, CARD-XREF-RECORD (50 bytes). */
record CardXref(String cardNum, String custId, String acctId) {
    static final int LENGTH = 50;

    // Replaces READ XREF-FILE INTO CARD-XREF-RECORD.
    static CardXref parse(String record) {
        return new CardXref(
                record.substring(0, 16),     // XREF-CARD-NUM  X(16)
                record.substring(16, 25),    // XREF-CUST-ID   9(09)
                record.substring(25, 36));   // XREF-ACCT-ID   9(11)
    }
}
