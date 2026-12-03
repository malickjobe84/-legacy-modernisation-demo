package intcalc;

/** Helpers for fixed-width record text. */
final class Records {
    private Records() {
    }

    // Replaces a LINE SEQUENTIAL read: a short line is padded with spaces to the record length.
    static String pad(String line, int length) {
        if (line.length() >= length) {
            return line.substring(0, length);
        }
        return line + " ".repeat(length - line.length());
    }
}
