package intcalc;

import java.math.BigDecimal;

/** Interest rate for a group, type and category: copybook CVTRA02Y, DIS-GROUP-RECORD (50 bytes). */
record DisclosureGroup(String groupId, String typeCd, String catCd, BigDecimal intRate) {
    static final int LENGTH = 50;
    static final int KEY_LENGTH = 16;

    // Replaces READ DISCGRP-FILE INTO DIS-GROUP-RECORD.
    static DisclosureGroup parse(String record) {
        return new DisclosureGroup(
                record.substring(0, 10),                     // DIS-ACCT-GROUP-ID  X(10)
                record.substring(10, 12),                    // DIS-TRAN-TYPE-CD   X(02)
                record.substring(12, 16),                    // DIS-TRAN-CAT-CD    9(04)
                Zoned.parse(record.substring(16, 22), 2));   // DIS-INT-RATE       S9(04)V99
    }

    // Replaces building FD-DISCGRP-KEY (group X(10) + type X(02) + category 9(04)).
    static String key(String groupId, String typeCd, String catCd) {
        return Records.pad(groupId, 10) + typeCd + catCd;
    }
}
