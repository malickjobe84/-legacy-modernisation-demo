package intcalc;

import static intcalc.TestRecords.account;
import static intcalc.TestRecords.amount;
import static intcalc.TestRecords.discgrp;
import static intcalc.TestRecords.tcatbal;
import static intcalc.TestRecords.xref;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** One test per business rule in docs/INTCALC_DEEP_DIVE.md, section 3 (rules 1-21) and section 4.4. */
class BusinessRulesTest {
    @TempDir
    Path dir;
    ProgramRun run;

    @BeforeEach
    void setUp() {
        run = new ProgramRun(dir);
        run.discgrp.add(discgrp("DEFAULT", "01", 1, "15.00"));
        run.discgrp.add(discgrp("DEFAULT", "01", 2, "25.00"));
        run.discgrp.add(discgrp("DEFAULT", "02", 1, "0.00"));
    }

    /** Adds an account with a card and no category balances. */
    private void addAccount(long id, String group, String balance) {
        run.accounts.add(account(id, group, balance, "7.00", "8.00"));
        run.xref.add(xref(id));
    }

    private static BigDecimal bd(String s) {
        return new BigDecimal(s);
    }

    private static List<String> amounts(ProgramRun.Result r) {
        return r.transactions().stream().map(t -> amount(t.get("TRAN-AMT")).toPlainString()).toList();
    }

    private static List<String> descriptions(ProgramRun.Result r) {
        return r.transactions().stream().map(t -> t.get("TRAN-DESC").trim()).toList();
    }

    private static BigDecimal balance(ProgramRun.Result r, long id) {
        return amount(r.account(id).get("ACCT-CURR-BAL"));
    }

    private static void assertAbend(ProgramRun.Result r, String message, String fileStatus) {
        assertEquals(999, r.abendCode());
        List<String> out = r.sysout();
        int at = out.indexOf(message);
        assertTrue(at >= 0, "missing [" + message + "] in " + out);
        assertEquals("FILE STATUS IS: NNNN" + fileStatus, out.get(at + 1));
        assertEquals("ABENDING PROGRAM", out.get(at + 2));
        assertFalse(out.contains("END OF EXECUTION OF PROGRAM CBACT04C"));
    }

    @Test
    @DisplayName("Rule 1: balances are read in key order until end of file (status 10)")
    void rule01ReadInKeyOrderUntilEndOfFile() {
        addAccount(1, "G", "0.00");
        addAccount(2, "G", "0.00");
        addAccount(3, "G", "0.00");
        run.tcatbal.add(tcatbal(2, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(1, "01", 2, "1200.00"));
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(3, "01", 1, "1200.00"));

        ProgramRun.Result r = run.run();

        assertEquals(0, r.abendCode());
        assertEquals(List.of("15.00", "25.00", "15.00", "15.00"), amounts(r));
        assertEquals(List.of("Int. for a/c 00000000001", "Int. for a/c 00000000001",
                "Int. for a/c 00000000002", "Int. for a/c 00000000003"), descriptions(r));
        assertEquals("END OF EXECUTION OF PROGRAM CBACT04C", r.sysout().get(r.sysout().size() - 1));
    }

    @Test
    @DisplayName("Rule 1: any other read status on the balance file stops the job")
    void rule01OtherReadStatusStopsTheJob() {
        addAccount(1, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.dataSets = p -> new FailingDataSets(p, "readNextTcatbal", "30");

        assertAbend(run.run(), "ERROR READING TRANSACTION CATEGORY FILE", "0030");
    }

    @Test
    @DisplayName("Rule 2: one account's balances are a group; account and card are read once and the total is reset")
    void rule02RecordsForTheSameAccountAreAGroup() {
        addAccount(1, "G", "100.00");
        addAccount(2, "G", "100.00");
        addAccount(3, "G", "100.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(1, "01", 2, "1200.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(3, "01", 1, "1200.00"));
        FailingDataSets[] files = new FailingDataSets[1];
        run.dataSets = p -> files[0] = FailingDataSets.recording(p);

        ProgramRun.Result r = run.run();

        assertEquals(List.of("00000000001", "00000000002", "00000000003"), files[0].accountReads);
        assertEquals(bd("140.00"), balance(r, 1));
        assertEquals(bd("115.00"), balance(r, 2));
    }

    @Test
    @DisplayName("Rule 3: the previous account is updated when a new account starts, never on the first record")
    void rule03PreviousAccountUpdatedWhenANewOneStarts() {
        addAccount(1, "G", "0.00");
        addAccount(2, "G", "0.00");
        addAccount(3, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(3, "01", 1, "1200.00"));
        FailingDataSets[] files = new FailingDataSets[1];
        run.dataSets = p -> files[0] = FailingDataSets.recording(p);

        run.run();

        assertEquals(List.of("00000000001", "00000000002"), files[0].accountRewrites);
    }

    @Test
    @DisplayName("Rule 4: a missing account logs ACCOUNT NOT FOUND and stops the job")
    void rule04AccountMustExist() {
        run.xref.add(xref(9));
        run.tcatbal.add(tcatbal(9, "01", 1, "1200.00"));

        ProgramRun.Result r = run.run();

        assertTrue(r.sysout().contains("ACCOUNT NOT FOUND: 00000000009"));
        assertAbend(r, "ERROR READING ACCOUNT FILE", "0023");
        assertEquals(List.of(), r.transactions());
    }

    @Test
    @DisplayName("Rule 5: the card comes from the cross-reference read by account ID")
    void rule05CardComesFromCrossReference() {
        run.accounts.add(account(1, "G", "0.00", "0.00", "0.00"));
        run.xref.add(xref("4000123412341234", 1));
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));

        ProgramRun.Result r = run.run();

        assertEquals("4000123412341234", r.transactions().get(0).get("TRAN-CARD-NUM"));
    }

    @Test
    @DisplayName("Rule 5: an account with no cross-reference logs ACCOUNT NOT FOUND and stops the job")
    void rule05MissingCrossReferenceStopsTheJob() {
        run.accounts.add(account(1, "G", "0.00", "0.00", "0.00"));
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));

        ProgramRun.Result r = run.run();

        assertTrue(r.sysout().contains("ACCOUNT NOT FOUND: 00000000001"));
        assertAbend(r, "ERROR READING XREF FILE", "0023");
    }

    @Test
    @DisplayName("Rule 6: the rate is looked up by account group + type + category")
    void rule06RateKeyIsGroupTypeCategory() {
        run.discgrp.add(discgrp("GOLD", "01", 1, "12.00"));
        run.discgrp.add(discgrp("GOLD", "02", 1, "24.00"));
        run.discgrp.add(discgrp("GOLD", "01", 2, "6.00"));
        addAccount(1, "GOLD", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(1, "01", 2, "1200.00"));
        run.tcatbal.add(tcatbal(1, "02", 1, "1200.00"));

        ProgramRun.Result r = run.run();

        assertEquals(List.of("12.00", "6.00", "24.00"), amounts(r));
        assertFalse(r.sysout().contains("DISCLOSURE GROUP RECORD MISSING"));
    }

    @Test
    @DisplayName("Rule 7: a missing group falls back to DEFAULT for the same type and category, per category")
    void rule07MissingGroupFallsBackToDefault() {
        run.discgrp.add(discgrp("PARTIAL", "01", 1, "10.00"));
        addAccount(1, "PARTIAL", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(1, "01", 2, "1200.00"));

        ProgramRun.Result r = run.run();

        assertEquals(0, r.abendCode());
        assertEquals(List.of("10.00", "25.00"), amounts(r));
        List<String> out = r.sysout();
        int missing = out.indexOf("DISCLOSURE GROUP RECORD MISSING");
        assertEquals("TRY WITH DEFAULT GROUP CODE", out.get(missing + 1));
        assertEquals(1, out.stream().filter("DISCLOSURE GROUP RECORD MISSING"::equals).count());
    }

    @Test
    @DisplayName("Rule 8: if DEFAULT is also missing the job stops")
    void rule08MissingDefaultStopsTheJob() {
        addAccount(1, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 5, "1000.00"));

        ProgramRun.Result r = run.run();

        assertAbend(r, "ERROR READING DEFAULT DISCLOSURE GROUP", "0023");
        assertEquals(List.of(), r.transactions());
    }

    @Test
    @DisplayName("Rule 9: any other error reading the rate file stops the job")
    void rule09OtherRateFileErrorStopsTheJob() {
        addAccount(1, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1000.00"));
        run.dataSets = p -> new FailingDataSets(p, "readDiscgrp", "30");

        ProgramRun.Result r = run.run();

        assertAbend(r, "ERROR READING DISCLOSURE GROUP FILE", "0030");
        assertFalse(r.sysout().contains("TRY WITH DEFAULT GROUP CODE"));
    }

    @Test
    @DisplayName("Rule 10: a zero rate writes no transaction; a zero balance with a non-zero rate writes 0.00")
    void rule10ZeroRateMeansNoTransaction() {
        addAccount(1, "G", "500.00");
        addAccount(2, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "02", 1, "1000.00"));
        run.tcatbal.add(tcatbal(1, "01", 1, "0.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "0.00"));

        ProgramRun.Result r = run.run();

        assertEquals(List.of("0.00", "0.00"), amounts(r));
        assertEquals(bd("500.00"), balance(r, 1));
        assertEquals(bd("0.00"), amount(r.account(1).get("ACCT-CURR-CYC-CREDIT")));
    }

    @Test
    @DisplayName("Rule 11: monthly interest = balance x yearly rate / 1200")
    void rule11MonthlyInterestFormula() {
        assertEquals(bd("15.00"), Cbact04c.monthlyInterest(bd("1200.00"), bd("15.00")));
        assertEquals(bd("41.66"), Cbact04c.monthlyInterest(bd("2000.00"), bd("25.00")));
        assertEquals(bd("12499999.99"), Cbact04c.monthlyInterest(bd("999999999.99"), bd("15.00")));
    }

    @ParameterizedTest(name = "{0} at {1}% -> {2}")
    @CsvSource({
            "333.33, 15.00, 4.16",      // 4.166625: rounding would give 4.17
            "-333.33, 15.00, -4.16",    // cut off toward zero, not down
            "5999.99, 0.01, 0.04",      // 0.0499999: rounding would give 0.05
            "79.99, 17.99, 1.19",       // 1.19918: rounding would give 1.20
            "0.47, 19.99, 0.00",        // 0.0078: rounding would give 0.01
            "-79.99, 25.00, -1.66",     // rounding would give -1.67
            "-0.47, 1.00, 0.00"})       // -0.0039 cut off to zero; GnuCOBOL writes a positive zero
    @DisplayName("Rule 12: the result is cut off at 2 decimals, not rounded")
    void rule12CutOffNotRounded(String balance, String rate, String expected) {
        BigDecimal interest = Cbact04c.monthlyInterest(bd(balance), bd(rate));
        assertEquals(bd(expected), interest);
        assertEquals(TestRecords.zoned(expected, 9), Zoned.format(interest, 9, 2));
    }

    @Test
    @DisplayName("Rule 13: interest is added up per account from the already cut-off amounts")
    void rule13InterestAddedUpPerAccount() {
        addAccount(1, "G", "0.00");
        addAccount(2, "G", "0.00");
        run.discgrp.add(discgrp("DEFAULT", "01", 3, "15.00"));
        run.tcatbal.add(tcatbal(1, "01", 1, "333.33"));
        run.tcatbal.add(tcatbal(1, "01", 3, "333.33"));
        run.tcatbal.add(tcatbal(2, "01", 1, "0.00"));

        ProgramRun.Result r = run.run();

        assertEquals(List.of("4.16", "4.16", "0.00"), amounts(r));
        // 666.66 x 15 / 1200 cut off once would be 8.33.
        assertEquals(bd("8.32"), balance(r, 1));
    }

    @Test
    @DisplayName("Rule 14: each charge is one transaction record, filled as the COBOL does")
    void rule14TransactionRecordFields() {
        run.accounts.add(account(1, "G", "0.00", "0.00", "0.00"));
        run.xref.add(xref("4000123412341234", 1));
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(1, "01", 2, "1200.00"));

        ProgramRun.Result r = run.run();

        assertEquals(2, r.transactions().size());
        Map<String, String> t = r.transactions().get(0);
        assertEquals("2022071800000001", t.get("TRAN-ID"));
        assertEquals("2022071800000002", r.transactions().get(1).get("TRAN-ID"));
        assertEquals("01", t.get("TRAN-TYPE-CD"));
        assertEquals("0005", t.get("TRAN-CAT-CD"));
        assertEquals("System    ", t.get("TRAN-SOURCE"));
        assertEquals(TestRecords.pad("Int. for a/c 00000000001", 100), t.get("TRAN-DESC"));
        assertEquals("0000000150{", t.get("TRAN-AMT"));
        assertEquals("000000000", t.get("TRAN-MERCHANT-ID"));
        assertEquals(" ".repeat(50), t.get("TRAN-MERCHANT-NAME"));
        assertEquals(" ".repeat(50), t.get("TRAN-MERCHANT-CITY"));
        assertEquals(" ".repeat(10), t.get("TRAN-MERCHANT-ZIP"));
        assertEquals("4000123412341234", t.get("TRAN-CARD-NUM"));
        // Fixed clock 2022-07-18T10:11:12.345Z: hundredths 34, then 0000 hard-coded.
        assertEquals("2022-07-18-10.11.12.340000", t.get("TRAN-ORIG-TS"));
        assertEquals(t.get("TRAN-ORIG-TS"), t.get("TRAN-PROC-TS"));
        assertEquals(" ".repeat(20), t.get("FILLER"));
    }

    @Test
    @DisplayName("Rule 14: the transaction counter starts at 000001 in each run")
    void rule14CounterStartsAtOneEachRun() {
        addAccount(1, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));

        ProgramRun.Result first = run.run();
        ProgramRun.Result second = run.run();

        assertEquals("2022071800000001", first.transactions().get(0).get("TRAN-ID"));
        assertEquals("2022071800000001", second.transactions().get(0).get("TRAN-ID"));
    }

    @Test
    @DisplayName("Rule 14: a failed transaction write stops the job")
    void rule14WriteFailureStopsTheJob() {
        addAccount(1, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.dataSets = p -> new FailingDataSets(p, "writeTransaction", "34");

        assertAbend(run.run(), "ERROR WRITING TRANSACTION RECORD", "0034");
    }

    @Test
    @DisplayName("Rule 15: the update adds the total to the balance and zeroes the cycle totals")
    void rule15AccountUpdate() {
        addAccount(1, "G", "1000.00");
        addAccount(2, "G", "500.00");
        addAccount(3, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(1, "01", 2, "1200.00"));
        run.tcatbal.add(tcatbal(2, "02", 1, "1200.00"));   // rate 0: no interest, still rewritten
        run.tcatbal.add(tcatbal(3, "01", 1, "0.00"));

        ProgramRun.Result r = run.run();

        assertEquals(bd("1040.00"), balance(r, 1));
        assertEquals(bd("500.00"), balance(r, 2));
        for (long id : new long[] {1, 2}) {
            assertEquals("00000000000{", r.account(id).get("ACCT-CURR-CYC-CREDIT"));
            assertEquals("00000000000{", r.account(id).get("ACCT-CURR-CYC-DEBIT"));
        }
    }

    @Test
    @DisplayName("Rule 15: a failed rewrite stops the job")
    void rule15RewriteFailureStopsTheJob() {
        addAccount(1, "G", "0.00");
        addAccount(2, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "1200.00"));
        run.dataSets = p -> new FailingDataSets(p, "rewriteAccount", "22");

        assertAbend(run.run(), "ERROR RE-WRITING ACCOUNT FILE", "0022");
    }

    @Test
    @DisplayName("Rule 16: the last account gets its transactions but is never updated")
    void rule16LastAccountNeverUpdated() {
        addAccount(1, "G", "100.00");
        addAccount(2, "G", "100.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "1200.00"));

        ProgramRun.Result r = run.run();

        assertEquals(List.of("15.00", "15.00"), amounts(r));
        assertEquals(bd("115.00"), balance(r, 1));
        assertEquals(bd("100.00"), balance(r, 2));
        assertEquals(bd("7.00"), amount(r.account(2).get("ACCT-CURR-CYC-CREDIT")));
        assertEquals(bd("8.00"), amount(r.account(2).get("ACCT-CURR-CYC-DEBIT")));
    }

    @Test
    @DisplayName("Rule 17: account status, expiry date and credit limit are not checked")
    void rule17StatusAndDatesNotChecked() {
        run.accounts.add(account(1, "N", "G", "0.00", "0.00", "0.00", "2001-01-01"));
        run.xref.add(xref(1));
        addAccount(2, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "99999999.00"));   // far above the 5000.00 credit limit
        run.tcatbal.add(tcatbal(2, "01", 1, "0.00"));

        ProgramRun.Result r = run.run();

        assertEquals(List.of("1249999.98", "0.00"), amounts(r));
        assertEquals(bd("1249999.98"), balance(r, 1));
    }

    @Test
    @DisplayName("Rule 18: the category balance file is not changed")
    void rule18CategoryBalancesUnchanged() throws IOException {
        addAccount(1, "G", "0.00");
        addAccount(2, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "1200.00"));
        String before = String.join("\n", run.tcatbal) + "\n";

        ProgramRun.Result r = run.run();

        assertEquals(before, Files.readString(r.paths().tcatbalf()));
    }

    @ParameterizedTest(name = "{0} status {1}")
    @CsvSource(delimiter = '|', value = {
            "openTcatbal   | 35 | ERROR OPENING TRANSACTION CATEGORY BALANCE",
            "openXref      | 35 | ERROR OPENING CROSS REF FILE35",
            "openDiscgrp   | 35 | ERROR OPENING DALY REJECTS FILE",
            "openAccount   | 35 | ERROR OPENING ACCOUNT MASTER FILE",
            "openTransact  | 30 | ERROR OPENING TRANSACTION FILE",
            "closeTcatbal  | 30 | ERROR CLOSING TRANSACTION BALANCE FILE",
            "closeXref     | 30 | ERROR CLOSING CROSS REF FILE",
            "closeDiscgrp  | 30 | ERROR CLOSING DISCLOSURE GROUP FILE",
            "closeAccount  | 30 | ERROR CLOSING ACCOUNT FILE",
            "closeTransact | 30 | ERROR CLOSING TRANSACTION FILE"})
    @DisplayName("Rule 19: a failure on any open or close stops the job")
    void rule19OpenOrCloseFailureStopsTheJob(String statement, String status, String message) {
        addAccount(1, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.dataSets = p -> new FailingDataSets(p, statement, status);

        assertAbend(run.run(), message, "00" + status);
    }

    @Test
    @DisplayName("Rule 19: a missing input file fails its OPEN with status 35")
    void rule19MissingFileGivesStatus35() throws IOException {
        addAccount(1, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.dataSets = p -> {
            try {
                Files.deleteIfExists(p.xreffile());
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return new DataSets(p);
        };

        assertAbend(run.run(), "ERROR OPENING CROSS REF FILE35", "0035");
    }

    @ParameterizedTest(name = "status {0} -> {1}")
    @CsvSource({"00, 0000", "23, 0023", "35, 0035", "9A, 9065", "93, 9051", "4x, 4120"})
    @DisplayName("Rule 20: every stop logs the 4-digit file status, then ends with abend code 999")
    void rule20EveryStopIsTheSame(String status, String shown) {
        assertEquals(shown, Cbact04c.ioStatus04(status));
    }

    @Test
    @DisplayName("Rule 20: the abend code is 999")
    void rule20AbendCode() {
        addAccount(1, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 5, "1.00"));

        ProgramRun.Result r = run.run();

        assertEquals(999, r.abendCode());
        assertEquals("ABENDING PROGRAM", r.sysout().get(r.sysout().size() - 1));
    }

    @Test
    @DisplayName("Rule 21: every balance record is written to the job log")
    void rule21EveryBalanceRecordLogged() {
        addAccount(1, "DEFAULT", "0.00");
        addAccount(2, "DEFAULT", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(1, "02", 1, "-50.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "0.00"));

        ProgramRun.Result r = run.run();

        assertEquals(List.of("START OF EXECUTION OF PROGRAM CBACT04C",
                run.tcatbal.get(0), run.tcatbal.get(1), run.tcatbal.get(2),
                "END OF EXECUTION OF PROGRAM CBACT04C"), r.sysout());
    }

    @Test
    @DisplayName("4.4: a negative (credit) balance gives negative interest")
    void negativeBalanceGivesNegativeInterest() {
        addAccount(1, "G", "-50.00");
        addAccount(2, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "-1234.56"));
        run.tcatbal.add(tcatbal(1, "01", 2, "-999.99"));
        run.tcatbal.add(tcatbal(2, "01", 1, "0.00"));

        ProgramRun.Result r = run.run();

        assertEquals(List.of("-15.43", "-20.83", "0.00"), amounts(r));
        assertEquals("0000000154L", r.transactions().get(0).get("TRAN-AMT"));
        assertEquals(bd("-86.26"), balance(r, 1));
    }

    @Test
    @DisplayName("4.4: monthly interest above S9(9)V99 loses its leading digits without warning")
    void monthlyInterestOverflowLosesLeadingDigits() {
        // 999999999.99 x 9999.99 / 1200 = 8333324999.9166...
        assertEquals(bd("333324999.91"), Cbact04c.monthlyInterest(bd("999999999.99"), bd("9999.99")));
        assertEquals(bd("-333324999.91"), Cbact04c.monthlyInterest(bd("-999999999.99"), bd("9999.99")));
    }

    @Test
    @DisplayName("4.4: an account balance above S9(10)V99 loses its leading digits without warning")
    void accountBalanceOverflowLosesLeadingDigits() {
        addAccount(1, "G", "9999999999.99");
        addAccount(2, "G", "0.00");
        run.tcatbal.add(tcatbal(1, "01", 1, "1200.00"));
        run.tcatbal.add(tcatbal(2, "01", 1, "0.00"));

        ProgramRun.Result r = run.run();

        assertEquals(bd("14.99"), balance(r, 1));
    }

    @Test
    @DisplayName("4.4: the rate has 2 decimals (S9(4)V99)")
    void rateHasTwoDecimals() {
        DisclosureGroup g = DisclosureGroup.parse(discgrp("G", "01", 1, "9999.99"));
        assertEquals(bd("9999.99"), g.intRate());
        assertEquals(bd("-1.50"), DisclosureGroup.parse(discgrp("G", "01", 1, "-1.50")).intRate());
    }
}
