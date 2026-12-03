package intcalc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Runs the Java CBACT04C on the golden-master inputs in harness/expected/ and compares every
 * output record, field by field, with what the COBOL wrote. Only TRAN-ORIG-TS and TRAN-PROC-TS
 * are masked. Any difference fails the test.
 */
class GoldenMasterEquivalenceTest {
    private static final Path EXPECTED = Path.of(System.getProperty("harness.expected", "../harness/expected"));
    private static final Path REPORT = Path.of(System.getProperty("report.dir", "target"), "equivalence-report.txt");
    private static final String RUN_PARM = "2022071800";

    @TempDir
    Path work;

    @BeforeAll
    static void startReport() throws IOException {
        Files.deleteIfExists(REPORT);
    }

    @ParameterizedTest(name = "scenario {0}")
    @ValueSource(strings = {"main", "abend_default_missing"})
    void javaMatchesCobolGoldenMaster(String scenario) throws IOException {
        Path expected = EXPECTED.resolve(scenario);
        Path input = expected.resolve("input");
        Files.copy(input.resolve("acctdata.txt"), work.resolve("acctdata.txt"));
        DataSets.Paths paths = new DataSets.Paths(input.resolve("tcatbal.txt"), input.resolve("cardxref.txt"),
                input.resolve("discgrp.txt"), work.resolve("acctdata.txt"), work.resolve("transactions.txt"));

        ProgramRun.Result java = ProgramRun.runOn(paths, new DataSets(paths), RUN_PARM, Clock.systemDefaultZone(), null);

        Comparison c = new Comparison();
        List<String> cobolTransactions = readLines(expected.resolve("transactions.txt"));
        List<Map<String, String>> javaTransactions = new ArrayList<>();
        for (Map<String, String> t : java.transactions()) {
            Map<String, String> masked = new java.util.LinkedHashMap<>(t);
            masked.put("TRAN-ORIG-TS", Layouts.maskTimestamp(t.get("TRAN-ORIG-TS")));
            masked.put("TRAN-PROC-TS", Layouts.maskTimestamp(t.get("TRAN-PROC-TS")));
            javaTransactions.add(masked);
        }
        c.compareFile("TRANSACT", cobolTransactions, javaTransactions, Layouts.TRANSACTION);

        List<String> cobolAccounts = readLines(expected.resolve("accounts.txt"));
        c.compareFile("ACCTFILE", cobolAccounts, new ArrayList<>(java.accounts().values()), Layouts.ACCOUNT);

        List<String> cobolSysout = programDisplayLines(readLines(expected.resolve("sysout.txt")));
        c.compareLines("SYSOUT", cobolSysout, java.sysout());

        int cobolReturnCode = returnCode(readLines(expected.resolve("sysout.txt")));
        c.compareValue("RETURN-CODE", cobolReturnCode, java.abendCode() % 256);

        String summary = String.format(
                "scenario %-22s accounts=%d transactions=%d records=%d fields=%d sysout-lines=%d differences=%d",
                scenario, cobolAccounts.size(), cobolTransactions.size(), c.records, c.fields, c.sysoutLines,
                c.differences.size());
        System.out.println(summary);
        c.differences.forEach(System.out::println);
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, summary + System.lineSeparator(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        assertTrue(c.records > 0, "nothing compared");
        assertEquals(List.of(), c.differences, "Java differs from the COBOL golden master");
    }

    /** Counts what was compared and lists every difference found. */
    private static final class Comparison {
        final List<String> differences = new ArrayList<>();
        int records;
        int fields;
        int sysoutLines;

        void compareFile(String file, List<String> cobolLines, List<Map<String, String>> java,
                         List<Layouts.Field> layout) {
            if (cobolLines.size() != java.size()) {
                differences.add(file + ": COBOL wrote " + cobolLines.size() + " records, Java wrote " + java.size());
            }
            for (int i = 0; i < Math.min(cobolLines.size(), java.size()); i++) {
                Map<String, String> cobol = Layouts.split(cobolLines.get(i), layout);
                records++;
                for (Layouts.Field f : layout) {
                    fields++;
                    String expected = cobol.get(f.name());
                    String actual = java.get(i).get(f.name());
                    if (!expected.equals(actual)) {
                        differences.add(String.format("%s record %d %s: COBOL [%s] Java [%s]",
                                file, i + 1, f.name(), expected, actual));
                    }
                }
            }
        }

        void compareLines(String what, List<String> cobol, List<String> java) {
            if (cobol.size() != java.size()) {
                differences.add(what + ": COBOL has " + cobol.size() + " lines, Java has " + java.size());
            }
            for (int i = 0; i < Math.min(cobol.size(), java.size()); i++) {
                sysoutLines++;
                if (!cobol.get(i).equals(java.get(i))) {
                    differences.add(String.format("%s line %d: COBOL [%s] Java [%s]", what, i + 1, cobol.get(i), java.get(i)));
                }
            }
        }

        void compareValue(String what, int cobol, int java) {
            if (cobol != java) {
                differences.add(what + ": COBOL " + cobol + " Java " + java);
            }
        }
    }

    /** Drops the lines that come from the harness and the runtime, not from CBACT04C's DISPLAYs. */
    private static List<String> programDisplayLines(List<String> sysout) {
        return sysout.stream()
                .filter(l -> !l.startsWith("CEE3ABD: "))      // harness stub for the LE abend service
                .filter(l -> !l.startsWith("libcob: "))       // GnuCOBOL implicit CLOSE warnings
                .filter(l -> !l.startsWith("RETURN CODE: "))  // added by scripts/run_cobol.sh
                .toList();
    }

    private static int returnCode(List<String> sysout) {
        return sysout.stream().filter(l -> l.startsWith("RETURN CODE: "))
                .map(l -> Integer.parseInt(l.substring("RETURN CODE: ".length()).trim()))
                .findFirst().orElseThrow();
    }

    private static List<String> readLines(Path file) throws IOException {
        return Files.exists(file) ? Files.readAllLines(file, StandardCharsets.ISO_8859_1) : List.of();
    }
}
