package intcalc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Output record layouts, written out again from the copybooks so the tests do not depend on
 * how the Java code builds its records.
 */
final class Layouts {
    record Field(String name, int length) {
    }

    /** CVTRA05Y TRAN-RECORD, 350 bytes. */
    static final List<Field> TRANSACTION = List.of(
            new Field("TRAN-ID", 16), new Field("TRAN-TYPE-CD", 2), new Field("TRAN-CAT-CD", 4),
            new Field("TRAN-SOURCE", 10), new Field("TRAN-DESC", 100), new Field("TRAN-AMT", 11),
            new Field("TRAN-MERCHANT-ID", 9), new Field("TRAN-MERCHANT-NAME", 50),
            new Field("TRAN-MERCHANT-CITY", 50), new Field("TRAN-MERCHANT-ZIP", 10),
            new Field("TRAN-CARD-NUM", 16), new Field("TRAN-ORIG-TS", 26), new Field("TRAN-PROC-TS", 26),
            new Field("FILLER", 20));

    /** CVACT01Y ACCOUNT-RECORD, 300 bytes. */
    static final List<Field> ACCOUNT = List.of(
            new Field("ACCT-ID", 11), new Field("ACCT-ACTIVE-STATUS", 1), new Field("ACCT-CURR-BAL", 12),
            new Field("ACCT-CREDIT-LIMIT", 12), new Field("ACCT-CASH-CREDIT-LIMIT", 12),
            new Field("ACCT-OPEN-DATE", 10), new Field("ACCT-EXPIRAION-DATE", 10),
            new Field("ACCT-REISSUE-DATE", 10), new Field("ACCT-CURR-CYC-CREDIT", 12),
            new Field("ACCT-CURR-CYC-DEBIT", 12), new Field("ACCT-ADDR-ZIP", 10),
            new Field("ACCT-GROUP-ID", 10), new Field("FILLER", 178));

    static final String TIMESTAMP_MASK = "YYYY-MM-DD-HH.MI.SS.NN0000";
    static final String TIMESTAMP_PATTERN = "\\d{4}-\\d{2}-\\d{2}-\\d{2}\\.\\d{2}\\.\\d{2}\\.\\d{2}0000";

    private Layouts() {
    }

    static int length(List<Field> layout) {
        return layout.stream().mapToInt(Field::length).sum();
    }

    /** Splits a record (trailing spaces may be missing) into its fields, in copybook order. */
    static Map<String, String> split(String line, List<Field> layout) {
        int length = length(layout);
        if (line.length() > length) {
            throw new IllegalArgumentException("record longer than " + length + ": " + line.length());
        }
        String rec = line + " ".repeat(length - line.length());
        Map<String, String> fields = new LinkedHashMap<>();
        int pos = 0;
        for (Field f : layout) {
            fields.put(f.name(), rec.substring(pos, pos + f.length()));
            pos += f.length();
        }
        return fields;
    }

    /** Checks a timestamp has the DB2 layout and replaces it with the mask, as DUMPDATA does. */
    static String maskTimestamp(String ts) {
        if (!ts.matches(TIMESTAMP_PATTERN)) {
            throw new AssertionError("unexpected timestamp layout [" + ts + "]");
        }
        return TIMESTAMP_MASK;
    }
}
