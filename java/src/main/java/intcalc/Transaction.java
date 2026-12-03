package intcalc;

import java.math.BigDecimal;

/** Transaction record: copybook CVTRA05Y, TRAN-RECORD (350 bytes). */
record Transaction(String tranId, String typeCd, String catCd, String source, String desc,
                   BigDecimal amount, String merchantId, String merchantName, String merchantCity,
                   String merchantZip, String cardNum, String origTs, String procTs) {
    static final int LENGTH = 350;

    // Replaces WRITE FD-TRANFILE-REC FROM TRAN-RECORD (fields in copybook order).
    String record() {
        String rec = Records.pad(tranId, 16)        // TRAN-ID             X(16)
                + Records.pad(typeCd, 2)            // TRAN-TYPE-CD        X(02)
                + catCd                             // TRAN-CAT-CD         9(04)
                + Records.pad(source, 10)           // TRAN-SOURCE         X(10)
                + Records.pad(desc, 100)            // TRAN-DESC           X(100)
                + Zoned.format(amount, 9, 2)        // TRAN-AMT            S9(09)V99
                + merchantId                        // TRAN-MERCHANT-ID    9(09)
                + Records.pad(merchantName, 50)     // TRAN-MERCHANT-NAME  X(50)
                + Records.pad(merchantCity, 50)     // TRAN-MERCHANT-CITY  X(50)
                + Records.pad(merchantZip, 10)      // TRAN-MERCHANT-ZIP   X(10)
                + Records.pad(cardNum, 16)          // TRAN-CARD-NUM       X(16)
                + Records.pad(origTs, 26)           // TRAN-ORIG-TS        X(26)
                + Records.pad(procTs, 26);          // TRAN-PROC-TS        X(26)
        return Records.pad(rec, LENGTH);            // FILLER              X(20)
    }
}
