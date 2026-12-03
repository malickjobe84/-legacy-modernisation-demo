package intcalc;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Java version of app/cbl/CBACT04C.cbl, the monthly interest calculator (job INTCALC).
 *
 * For every category balance it looks up the yearly rate of the account's disclosure group,
 * writes one interest transaction, and adds the account's total interest to its balance.
 * Each method replaces one COBOL paragraph and keeps its logic, including its oddities;
 * see docs/INTCALC_DEEP_DIVE.md and the "Decisions for a human" in the pull request.
 */
public class Cbact04c {
    static final int ABEND_CODE = 999;
    private static final BigDecimal TWELVE_HUNDRED = new BigDecimal(1200);
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final DataSets files;
    private final String parmDate;
    private final PrintStream sysout;
    private final Clock clock;

    // WORKING-STORAGE
    private boolean endOfFile = false;                // END-OF-FILE
    private String lastAcctNum = " ".repeat(11);      // WS-LAST-ACCT-NUM
    private BigDecimal monthlyInt = ZERO;             // WS-MONTHLY-INT  S9(09)V99
    private BigDecimal totalInt = ZERO;               // WS-TOTAL-INT    S9(09)V99
    private boolean firstTime = true;                 // WS-FIRST-TIME
    long recordCount = 0;                             // WS-RECORD-COUNT 9(09), counted but never shown
    int tranIdSuffix = 0;                             // WS-TRANID-SUFFIX 9(06)
    private TranCatBalance tranCatBal;                // TRAN-CAT-BAL-RECORD
    private CardXref xref;                            // CARD-XREF-RECORD
    private DisclosureGroup disGroup;                 // DIS-GROUP-RECORD
    private Account account;                          // ACCOUNT-RECORD

    // Replaces the LINKAGE SECTION: PARM-DATE is always taken as 10 characters (PARM-LENGTH is not checked).
    Cbact04c(DataSets files, String parm, PrintStream sysout, Clock clock) {
        this.files = files;
        this.parmDate = Records.pad(parm == null ? "" : parm, 10);
        this.sysout = sysout;
        this.clock = clock;
    }

    // Replaces EXEC PGM=CBACT04C,PARM='...' with DD statements given as NAME=path arguments.
    public static void main(String[] args) {
        Map<String, String> dd = new HashMap<>();
        for (String arg : args) {
            int eq = arg.indexOf('=');
            if (eq > 0) {
                dd.put(arg.substring(0, eq).toUpperCase(), arg.substring(eq + 1));
            }
        }
        for (String name : new String[] {"PARM", "TCATBALF", "XREFFILE", "DISCGRP", "ACCTFILE", "TRANSACT"}) {
            if (!dd.containsKey(name)) {
                System.err.println("usage: Cbact04c PARM=2022071800 TCATBALF=<file> XREFFILE=<file>"
                        + " DISCGRP=<file> ACCTFILE=<file> TRANSACT=<file>  (missing " + name + ")");
                System.exit(16);
            }
        }
        DataSets files = new DataSets(new DataSets.Paths(Path.of(dd.get("TCATBALF")),
                Path.of(dd.get("XREFFILE")), Path.of(dd.get("DISCGRP")),
                Path.of(dd.get("ACCTFILE")), Path.of(dd.get("TRANSACT"))));
        Cbact04c program = new Cbact04c(files, dd.get("PARM"), System.out, Clock.systemDefaultZone());
        try {
            program.run();
        } catch (Abend abend) {
            System.out.flush();
            System.err.println(abend.getMessage());
            System.exit(abend.code());
        }
    }

    // Replaces the PROCEDURE DIVISION main line (lines 180-230).
    public void run() {
        try {
            display("START OF EXECUTION OF PROGRAM CBACT04C");
            openTcatbalFile();
            openXrefFile();
            openDiscgrpFile();
            openAccountFile();
            openTransactFile();

            while (!endOfFile) {
                if (!endOfFile) {
                    getNextTcatbal();
                    if (!endOfFile) {
                        recordCount++;
                        display(tranCatBal.record());
                        if (!tranCatBal.acctId().equals(lastAcctNum)) {
                            if (firstTime) {
                                firstTime = false;
                            } else {
                                updateAccount();
                            }
                            totalInt = ZERO;
                            lastAcctNum = tranCatBal.acctId();
                            getAcctData(tranCatBal.acctId());
                            getXrefData(tranCatBal.acctId());
                        }
                        getInterestRate(DisclosureGroup.key(account.groupId(), tranCatBal.typeCd(), tranCatBal.catCd()));
                        if (disGroup.intRate().signum() != 0) {
                            computeInterest();
                            computeFees();
                        }
                    }
                } else {
                    // Never reached, as in the COBOL: the loop test runs first, so the last
                    // account is never updated. Kept on purpose (decision D1).
                    updateAccount();
                }
            }

            closeTcatbalFile();
            closeXrefFile();
            closeDiscgrpFile();
            closeAccountFile();
            closeTransactFile();

            display("END OF EXECUTION OF PROGRAM CBACT04C");
        } catch (Abend abend) {
            files.closeAfterAbend();
            throw abend;
        }
    }

    // Replaces 0000-TCATBALF-OPEN.
    private void openTcatbalFile() {
        String status = files.openTcatbal();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR OPENING TRANSACTION CATEGORY BALANCE", status);
        }
    }

    // Replaces 0100-XREFFILE-OPEN.
    private void openXrefFile() {
        String status = files.openXref();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR OPENING CROSS REF FILE" + status, status);
        }
    }

    // Replaces 0200-DISCGRP-OPEN (the message names the wrong file, as in the COBOL: decision D3).
    private void openDiscgrpFile() {
        String status = files.openDiscgrp();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR OPENING DALY REJECTS FILE", status);
        }
    }

    // Replaces 0300-ACCTFILE-OPEN.
    private void openAccountFile() {
        String status = files.openAccount();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR OPENING ACCOUNT MASTER FILE", status);
        }
    }

    // Replaces 0400-TRANFILE-OPEN.
    private void openTransactFile() {
        String status = files.openTransact();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR OPENING TRANSACTION FILE", status);
        }
    }

    // Replaces 1000-TCATBALF-GET-NEXT.
    private void getNextTcatbal() {
        DataSets.Read<TranCatBalance> read = files.readNextTcatbal();
        if (read.status().equals(DataSets.OK)) {
            tranCatBal = read.record();
        } else if (read.status().equals(DataSets.END_OF_FILE)) {
            endOfFile = true;
        } else {
            failWith("ERROR READING TRANSACTION CATEGORY FILE", read.status());
        }
    }

    // Replaces 1050-UPDATE-ACCOUNT.
    private void updateAccount() {
        account.setCurrBal(Zoned.fit(account.currBal().add(totalInt), 10, 2));
        account.setCurrCycCredit(BigDecimal.ZERO);
        account.setCurrCycDebit(BigDecimal.ZERO);
        String status = files.rewriteAccount(account);
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR RE-WRITING ACCOUNT FILE", status);
        }
    }

    // Replaces 1100-GET-ACCT-DATA.
    private void getAcctData(String acctId) {
        DataSets.Read<Account> read = files.readAccount(acctId);
        if (isInvalidKey(read.status())) {
            display("ACCOUNT NOT FOUND: " + acctId);
        }
        if (!read.status().equals(DataSets.OK)) {
            failWith("ERROR READING ACCOUNT FILE", read.status());
        }
        account = read.record();
    }

    // Replaces 1110-GET-XREF-DATA (same "ACCOUNT NOT FOUND" text as 1100, as in the COBOL: decision D5).
    private void getXrefData(String acctId) {
        DataSets.Read<CardXref> read = files.readXrefByAcctId(acctId);
        if (isInvalidKey(read.status())) {
            display("ACCOUNT NOT FOUND: " + acctId);
        }
        if (!read.status().equals(DataSets.OK)) {
            failWith("ERROR READING XREF FILE", read.status());
        }
        xref = read.record();
    }

    // Replaces 1200-GET-INTEREST-RATE: a missing group falls back to DEFAULT for the same type and category.
    private void getInterestRate(String key) {
        DataSets.Read<DisclosureGroup> read = files.readDiscgrp(key);
        if (isInvalidKey(read.status())) {
            display("DISCLOSURE GROUP RECORD MISSING");
            display("TRY WITH DEFAULT GROUP CODE");
        }
        if (!read.status().equals(DataSets.OK) && !read.status().equals(DataSets.NOT_FOUND)) {
            failWith("ERROR READING DISCLOSURE GROUP FILE", read.status());
        }
        if (read.status().equals(DataSets.OK)) {
            disGroup = read.record();
        }
        if (read.status().equals(DataSets.NOT_FOUND)) {
            getDefaultInterestRate(DisclosureGroup.key("DEFAULT", key.substring(10, 12), key.substring(12, 16)));
        }
    }

    // Replaces 1200-A-GET-DEFAULT-INT-RATE.
    private void getDefaultInterestRate(String key) {
        DataSets.Read<DisclosureGroup> read = files.readDiscgrp(key);
        if (!read.status().equals(DataSets.OK)) {
            failWith("ERROR READING DEFAULT DISCLOSURE GROUP", read.status());
        }
        disGroup = read.record();
    }

    // Replaces 1300-COMPUTE-INTEREST: balance x rate / 1200, cut off (not rounded) to 2 decimals.
    private void computeInterest() {
        monthlyInt = monthlyInterest(tranCatBal.balance(), disGroup.intRate());
        totalInt = Zoned.fit(totalInt.add(monthlyInt), 9, 2);
        writeTransaction();
    }

    // Replaces COMPUTE WS-MONTHLY-INT = (TRAN-CAT-BAL * DIS-INT-RATE) / 1200 (no ROUNDED, no ON SIZE ERROR).
    static BigDecimal monthlyInterest(BigDecimal balance, BigDecimal yearlyRate) {
        BigDecimal exact = balance.multiply(yearlyRate).divide(TWELVE_HUNDRED, 2, RoundingMode.HALF_UP);
        return Zoned.fit(exact, 9, 2);
    }

    // Replaces 1300-B-WRITE-TX.
    private void writeTransaction() {
        tranIdSuffix = (tranIdSuffix + 1) % 1_000_000;
        String timestamp = db2FormatTimestamp();
        Transaction transaction = new Transaction(
                parmDate + String.format(Locale.ROOT, "%06d", tranIdSuffix),
                "01",
                "0005",
                "System",
                "Int. for a/c " + account.id(),
                monthlyInt,
                "000000000",
                "",
                "",
                "",
                xref.cardNum(),
                timestamp,
                timestamp);
        String status = files.writeTransaction(transaction);
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR WRITING TRANSACTION RECORD", status);
        }
    }

    // Replaces 1400-COMPUTE-FEES, which is empty in the COBOL ("To be implemented"): decision D2.
    private void computeFees() {
    }

    // Replaces 9000-TCATBALF-CLOSE.
    private void closeTcatbalFile() {
        String status = files.closeTcatbal();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR CLOSING TRANSACTION BALANCE FILE", status);
        }
    }

    // Replaces 9100-XREFFILE-CLOSE.
    private void closeXrefFile() {
        String status = files.closeXref();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR CLOSING CROSS REF FILE", status);
        }
    }

    // Replaces 9200-DISCGRP-CLOSE.
    private void closeDiscgrpFile() {
        String status = files.closeDiscgrp();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR CLOSING DISCLOSURE GROUP FILE", status);
        }
    }

    // Replaces 9300-ACCTFILE-CLOSE.
    private void closeAccountFile() {
        String status = files.closeAccount();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR CLOSING ACCOUNT FILE", status);
        }
    }

    // Replaces 9400-TRANFILE-CLOSE.
    private void closeTransactFile() {
        String status = files.closeTransact();
        if (!status.equals(DataSets.OK)) {
            failWith("ERROR CLOSING TRANSACTION FILE", status);
        }
    }

    // Replaces Z-GET-DB2-FORMAT-TIMESTAMP: YYYY-MM-DD-HH.MM.SS.hh0000 (hundredths of a second, then 0000).
    private String db2FormatTimestamp() {
        LocalDateTime now = LocalDateTime.now(clock);
        return String.format(Locale.ROOT, "%04d-%02d-%02d-%02d.%02d.%02d.%02d0000",
                now.getYear(), now.getMonthValue(), now.getDayOfMonth(),
                now.getHour(), now.getMinute(), now.getSecond(), now.getNano() / 10_000_000);
    }

    // Replaces 9999-ABEND-PROGRAM.
    private void abendProgram() {
        display("ABENDING PROGRAM");
        throw new Abend(ABEND_CODE);
    }

    // Replaces 9910-DISPLAY-IO-STATUS.
    private void displayIoStatus(String ioStatus) {
        display("FILE STATUS IS: NNNN" + ioStatus04(ioStatus));
    }

    // Replaces building IO-STATUS-04 in 9910-DISPLAY-IO-STATUS ("00"+status, or for non-numeric/9x: 1st char + code of 2nd).
    static String ioStatus04(String ioStatus) {
        boolean numeric = ioStatus.chars().allMatch(c -> c >= '0' && c <= '9');
        if (!numeric || ioStatus.charAt(0) == '9') {
            return ioStatus.charAt(0) + String.format(Locale.ROOT, "%03d", ioStatus.charAt(1) & 0xFF);
        }
        return "00" + ioStatus;
    }

    // Replaces the DISPLAY msg / MOVE status TO IO-STATUS / PERFORM 9910 / PERFORM 9999 sequence after a bad FILE STATUS.
    private void failWith(String message, String status) {
        display(message);
        displayIoStatus(status);
        abendProgram();
    }

    // Replaces the INVALID KEY condition (any FILE STATUS starting with '2').
    private static boolean isInvalidKey(String status) {
        return status.charAt(0) == '2';
    }

    // Replaces DISPLAY (job log, SYSOUT).
    private void display(String line) {
        sysout.println(line);
    }
}
