package intcalc;

import java.math.BigDecimal;

/**
 * Account master record: copybook CVACT01Y, ACCOUNT-RECORD (300 bytes).
 * The record text is kept as read so that the fields the program does not change are
 * written back byte for byte, as REWRITE ... FROM ACCOUNT-RECORD does.
 */
final class Account {
    static final int LENGTH = 300;
    private static final int CURR_BAL = 12;        // ACCT-CURR-BAL         S9(10)V99, bytes 13-24
    private static final int CYC_CREDIT = 78;      // ACCT-CURR-CYC-CREDIT  S9(10)V99, bytes 79-90
    private static final int CYC_DEBIT = 90;       // ACCT-CURR-CYC-DEBIT   S9(10)V99, bytes 91-102
    private static final int AMOUNT_LENGTH = 12;

    private final StringBuilder record;

    // Replaces READ ACCOUNT-FILE INTO ACCOUNT-RECORD.
    Account(String record) {
        this.record = new StringBuilder(Records.pad(record, LENGTH));
    }

    // Replaces ACCT-ID 9(11).
    String id() {
        return record.substring(0, 11);
    }

    // Replaces ACCT-GROUP-ID X(10), bytes 113-122.
    String groupId() {
        return record.substring(112, 122);
    }

    // Replaces reading ACCT-CURR-BAL.
    BigDecimal currBal() {
        return Zoned.parse(record.substring(CURR_BAL, CURR_BAL + AMOUNT_LENGTH), 2);
    }

    // Replaces storing into ACCT-CURR-BAL S9(10)V99.
    void setCurrBal(BigDecimal value) {
        setAmount(CURR_BAL, value);
    }

    // Replaces MOVE ... TO ACCT-CURR-CYC-CREDIT.
    void setCurrCycCredit(BigDecimal value) {
        setAmount(CYC_CREDIT, value);
    }

    // Replaces MOVE ... TO ACCT-CURR-CYC-DEBIT.
    void setCurrCycDebit(BigDecimal value) {
        setAmount(CYC_DEBIT, value);
    }

    // Replaces a store into one of the S9(10)V99 amount fields.
    private void setAmount(int offset, BigDecimal value) {
        record.replace(offset, offset + AMOUNT_LENGTH, Zoned.format(value, 10, 2));
    }

    // Replaces the ACCOUNT-RECORD group item (the 300 bytes written by REWRITE).
    String record() {
        return record.toString();
    }
}
