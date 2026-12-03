package intcalc;

import static intcalc.TestRecords.account;
import static intcalc.TestRecords.amount;
import static intcalc.TestRecords.discgrp;
import static intcalc.TestRecords.tcatbal;
import static intcalc.TestRecords.xref;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pins down the COBOL oddities the Java keeps on purpose (docs/INTCALC_DEEP_DIVE.md section 4).
 * Each one is a decision for a human; if the behaviour is changed, the matching test must change too.
 */
class DecisionsTest {
    @TempDir
    Path dir;
    ProgramRun run;

    @BeforeEach
    void setUp() {
        run = new ProgramRun(dir);
        run.discgrp.add(discgrp("DEFAULT", "01", 1, "15.00"));
        for (long id = 1; id <= 3; id++) {
            run.accounts.add(account(id, "DEFAULT", "100.00", "0.00", "0.00"));
            run.xref.add(xref(id));
        }
    }

    @Test
    @DisplayName("D2: 1400-COMPUTE-FEES is empty, so only interest is charged")
    void feesAreNotCharged() {
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "0.00"));

        ProgramRun.Result r = run.run();

        assertEquals(2, r.transactions().size());
        assertEquals(List.of("0005", "0005"), r.transactions().stream().map(t -> t.get("TRAN-CAT-CD")).toList());
        assertEquals(new BigDecimal("115.00"), amount(r.account(1).get("ACCT-CURR-BAL")));
    }

    @Test
    @DisplayName("D4: PARM-LENGTH is not checked; a short PARM is padded with spaces in TRAN-ID")
    void shortParmIsNotRejected() {
        run.parm = "2022";
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));

        ProgramRun.Result r = run.run();

        assertEquals(0, r.abendCode());
        assertEquals("2022      000001", r.transactions().get(0).get("TRAN-ID"));
    }

    @Test
    @DisplayName("D9: the 6-digit transaction counter wraps from 999999 to 000000")
    void counterWraps() {
        run.startSuffix = 999_998;
        run.tcatbal.add(tcatbal(1, "01", 1, "1.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "1.00"));

        ProgramRun.Result r = run.run();

        assertEquals(List.of("2022071800999999", "2022071800000000"),
                r.transactions().stream().map(t -> t.get("TRAN-ID")).toList());
    }

    @Test
    @DisplayName("D6: no restart protection; rewrites made before an abend stay in the account file")
    void updatesBeforeAnAbendAreKept() {
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(2, "01", 9, "1200.00"));   // no DEFAULT rate for 01/0009 -> abend

        ProgramRun.Result r = run.run();

        assertEquals(999, r.abendCode());
        assertEquals(new BigDecimal("115.00"), amount(r.account(1).get("ACCT-CURR-BAL")));
        assertEquals(1, r.transactions().size());
    }

    @Test
    @DisplayName("D7: an account with several cards gets the lowest card number")
    void severalCardsUseTheLowestCardNumber() {
        run.xref.add(xref("0000000000000001", 2));
        run.tcatbal.add(tcatbal(2, "01", 1, "1200.00"));

        ProgramRun.Result r = run.run();

        assertEquals("0000000000000001", r.transactions().get(0).get("TRAN-CARD-NUM"));
    }

    @Test
    @DisplayName("D3: the disclosure group OPEN error names the daily rejects file")
    void discgrpOpenMessageNamesTheWrongFile() {
        run.tcatbal.add(tcatbal(1, "01", 1, "1.00"));
        run.dataSets = p -> new FailingDataSets(p, "openDiscgrp", "35");

        ProgramRun.Result r = run.run();

        assertEquals(List.of("START OF EXECUTION OF PROGRAM CBACT04C", "ERROR OPENING DALY REJECTS FILE",
                "FILE STATUS IS: NNNN0035", "ABENDING PROGRAM"), r.sysout());
    }

    @Test
    @DisplayName("D5: account and cross-reference failures log the same ACCOUNT NOT FOUND text")
    void sameNotFoundTextForAccountAndXref() {
        run.xref.clear();
        run.tcatbal.add(tcatbal(1, "01", 1, "1.00"));

        ProgramRun.Result r = run.run();

        assertEquals("ACCOUNT NOT FOUND: 00000000001", r.sysout().get(2));
        assertEquals("ERROR READING XREF FILE", r.sysout().get(3));
    }
}
