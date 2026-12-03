package intcalc;

import java.util.Locale;

/** The program stopped the job, as CALL 'CEE3ABD' does on the mainframe. */
public final class Abend extends RuntimeException {
    private final int code;

    // Replaces CALL 'CEE3ABD' USING ABCODE, TIMING.
    Abend(int code) {
        super("USER ABEND U" + String.format(Locale.ROOT, "%04d", code));
        this.code = code;
    }

    // Replaces ABCODE (the user abend code).
    public int code() {
        return code;
    }
}
