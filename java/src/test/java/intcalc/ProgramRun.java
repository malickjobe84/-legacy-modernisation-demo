package intcalc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Writes input files to a directory, runs the Java CBACT04C on them and reads back the outputs. */
final class ProgramRun {
    static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2022-07-18T10:11:12.345Z"), ZoneOffset.UTC);

    final List<String> tcatbal = new ArrayList<>();
    final List<String> xref = new ArrayList<>();
    final List<String> discgrp = new ArrayList<>();
    final List<String> accounts = new ArrayList<>();
    private final Path dir;
    String parm = "2022071800";
    Function<DataSets.Paths, DataSets> dataSets = DataSets::new;
    Integer startSuffix;

    ProgramRun(Path dir) {
        this.dir = dir;
    }

    /** Outputs of one run. */
    record Result(int abendCode, List<String> sysout, List<Map<String, String>> transactions,
                  Map<String, Map<String, String>> accounts, DataSets.Paths paths) {
        Map<String, String> account(long id) {
            return accounts.get(TestRecords.acctId(id));
        }
    }

    DataSets.Paths paths() {
        return new DataSets.Paths(dir.resolve("tcatbal.txt"), dir.resolve("cardxref.txt"),
                dir.resolve("discgrp.txt"), dir.resolve("acctdata.txt"), dir.resolve("transactions.txt"));
    }

    Result run() {
        try {
            DataSets.Paths p = paths();
            write(p.tcatbalf(), tcatbal);
            write(p.xreffile(), xref);
            write(p.discgrp(), discgrp);
            write(p.acctfile(), accounts);
            return runOn(p, dataSets.apply(p), parm, FIXED_CLOCK, startSuffix);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Runs the program on files that already exist. */
    static Result runOn(DataSets.Paths p, DataSets files, String parm, Clock clock, Integer startSuffix)
            throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int abendCode = 0;
        try (PrintStream sysout = new PrintStream(out, true, StandardCharsets.ISO_8859_1)) {
            Cbact04c program = new Cbact04c(files, parm, sysout, clock);
            if (startSuffix != null) {
                program.tranIdSuffix = startSuffix;
            }
            try {
                program.run();
            } catch (Abend abend) {
                abendCode = abend.code();
            }
        }
        List<String> sysout = out.toString(StandardCharsets.ISO_8859_1).lines().toList();
        List<Map<String, String>> transactions = new ArrayList<>();
        if (Files.exists(p.transact())) {
            for (String line : Files.readAllLines(p.transact(), StandardCharsets.ISO_8859_1)) {
                transactions.add(Layouts.split(line, Layouts.TRANSACTION));
            }
        }
        Map<String, Map<String, String>> accounts = new LinkedHashMap<>();
        for (String line : Files.readAllLines(p.acctfile(), StandardCharsets.ISO_8859_1)) {
            Map<String, String> fields = Layouts.split(line, Layouts.ACCOUNT);
            accounts.put(fields.get("ACCT-ID"), fields);
        }
        return new Result(abendCode, sysout, transactions, accounts, p);
    }

    private static void write(Path file, List<String> lines) throws IOException {
        Files.write(file, lines, StandardCharsets.ISO_8859_1);
    }
}
