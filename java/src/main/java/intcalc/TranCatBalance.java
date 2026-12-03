package intcalc;

import java.math.BigDecimal;

/** One category balance: copybook CVTRA01Y, TRAN-CAT-BAL-RECORD (50 bytes). */
record TranCatBalance(String acctId, String typeCd, String catCd, BigDecimal balance, String record) {
    static final int LENGTH = 50;
    static final int KEY_LENGTH = 17;

    // Replaces READ TCATBAL-FILE INTO TRAN-CAT-BAL-RECORD.
    static TranCatBalance parse(String record) {
        return new TranCatBalance(
                record.substring(0, 11),                     // TRANCAT-ACCT-ID  9(11)
                record.substring(11, 13),                    // TRANCAT-TYPE-CD  X(02)
                record.substring(13, 17),                    // TRANCAT-CD       9(04)
                Zoned.parse(record.substring(17, 28), 2),    // TRAN-CAT-BAL     S9(09)V99
                record);
    }
}
