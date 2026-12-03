package intcalc;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The five files CBACT04C uses, one method per COBOL I/O statement. Each method returns the
 * two-character COBOL FILE STATUS so the program can check it exactly as the COBOL does.
 *
 * The inputs are the fixed-width text files that are loaded into the VSAM files on the
 * mainframe (one record per line). Indexed files are held in key order in memory.
 * ACCTFILE is opened for update: it is read at OPEN and written back, in key order, at CLOSE.
 * Output lines drop trailing spaces, as COBOL LINE SEQUENTIAL files do.
 */
class DataSets {
    static final String OK = "00";
    static final String END_OF_FILE = "10";
    static final String NOT_FOUND = "23";
    static final String IO_ERROR = "30";
    static final String FILE_NOT_FOUND = "35";

    /** Where each DD name points. */
    record Paths(Path tcatbalf, Path xreffile, Path discgrp, Path acctfile, Path transact) {
    }

    /** Result of a READ: the FILE STATUS and, when it is "00", the record. */
    record Read<T>(String status, T record) {
    }

    private final Paths paths;
    private Iterator<String> tcatbal;
    private Map<String, String> xrefByAcctId;
    private Map<String, String> discgrp;
    private TreeMap<String, String> accounts;
    private BufferedWriter transact;

    // Replaces the DD statements of app/jcl/INTCALC.jcl.
    DataSets(Paths paths) {
        this.paths = paths;
    }

    // Replaces OPEN INPUT TCATBAL-FILE (KSDS read in key order).
    String openTcatbal() {
        try {
            tcatbal = loadByKey(paths.tcatbalf(), TranCatBalance.LENGTH, TranCatBalance.KEY_LENGTH)
                    .values().iterator();
            return OK;
        } catch (IOException e) {
            return openStatus(e);
        }
    }

    // Replaces OPEN INPUT XREF-FILE, read through the alternate key XREF-ACCT-ID.
    String openXref() {
        try {
            xrefByAcctId = new TreeMap<>();
            for (String rec : loadByKey(paths.xreffile(), CardXref.LENGTH, 16).values()) {
                xrefByAcctId.putIfAbsent(CardXref.parse(rec).acctId(), rec);
            }
            return OK;
        } catch (IOException e) {
            return openStatus(e);
        }
    }

    // Replaces OPEN INPUT DISCGRP-FILE.
    String openDiscgrp() {
        try {
            discgrp = loadByKey(paths.discgrp(), DisclosureGroup.LENGTH, DisclosureGroup.KEY_LENGTH);
            return OK;
        } catch (IOException e) {
            return openStatus(e);
        }
    }

    // Replaces OPEN I-O ACCOUNT-FILE.
    String openAccount() {
        try {
            accounts = loadByKey(paths.acctfile(), Account.LENGTH, 11);
            return OK;
        } catch (IOException e) {
            return openStatus(e);
        }
    }

    // Replaces OPEN OUTPUT TRANSACT-FILE.
    String openTransact() {
        try {
            transact = Files.newBufferedWriter(paths.transact(), StandardCharsets.ISO_8859_1);
            return OK;
        } catch (IOException e) {
            return openStatus(e);
        }
    }

    // Replaces READ TCATBAL-FILE (sequential, next record).
    Read<TranCatBalance> readNextTcatbal() {
        if (!tcatbal.hasNext()) {
            return new Read<>(END_OF_FILE, null);
        }
        return new Read<>(OK, TranCatBalance.parse(tcatbal.next()));
    }

    // Replaces READ ACCOUNT-FILE (random, by ACCT-ID).
    Read<Account> readAccount(String acctId) {
        String rec = accounts.get(acctId);
        return rec == null ? new Read<>(NOT_FOUND, null) : new Read<>(OK, new Account(rec));
    }

    // Replaces READ XREF-FILE KEY IS FD-XREF-ACCT-ID (random, by alternate key).
    Read<CardXref> readXrefByAcctId(String acctId) {
        String rec = xrefByAcctId.get(acctId);
        return rec == null ? new Read<>(NOT_FOUND, null) : new Read<>(OK, CardXref.parse(rec));
    }

    // Replaces READ DISCGRP-FILE (random, by FD-DISCGRP-KEY).
    Read<DisclosureGroup> readDiscgrp(String key) {
        String rec = discgrp.get(key);
        return rec == null ? new Read<>(NOT_FOUND, null) : new Read<>(OK, DisclosureGroup.parse(rec));
    }

    // Replaces REWRITE FD-ACCTFILE-REC FROM ACCOUNT-RECORD.
    String rewriteAccount(Account account) {
        if (!accounts.containsKey(account.id())) {
            return NOT_FOUND;
        }
        accounts.put(account.id(), account.record());
        return OK;
    }

    // Replaces WRITE FD-TRANFILE-REC FROM TRAN-RECORD.
    String writeTransaction(Transaction transaction) {
        try {
            transact.write(transaction.record().stripTrailing());
            transact.write('\n');
            return OK;
        } catch (IOException e) {
            return IO_ERROR;
        }
    }

    // Replaces CLOSE TCATBAL-FILE.
    String closeTcatbal() {
        tcatbal = null;
        return OK;
    }

    // Replaces CLOSE XREF-FILE.
    String closeXref() {
        xrefByAcctId = null;
        return OK;
    }

    // Replaces CLOSE DISCGRP-FILE.
    String closeDiscgrp() {
        discgrp = null;
        return OK;
    }

    // Replaces CLOSE ACCOUNT-FILE (the updated master is saved here).
    String closeAccount() {
        try {
            List<String> lines = new ArrayList<>();
            for (String rec : accounts.values()) {
                lines.add(rec.stripTrailing());
            }
            Path saved = paths.acctfile().resolveSibling(paths.acctfile().getFileName() + ".new");
            Files.write(saved, lines, StandardCharsets.ISO_8859_1);
            Files.move(saved, paths.acctfile(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            accounts = null;
            return OK;
        } catch (IOException e) {
            return IO_ERROR;
        }
    }

    // Replaces CLOSE TRANSACT-FILE.
    String closeTransact() {
        try {
            transact.close();
            transact = null;
            return OK;
        } catch (IOException e) {
            return IO_ERROR;
        }
    }

    // Replaces the implicit CLOSE at abend: rewrites and writes already done are kept.
    void closeAfterAbend() {
        if (accounts != null) {
            closeAccount();
        }
        if (transact != null) {
            closeTransact();
        }
    }

    // Replaces the FILE STATUS set by a failed OPEN: 35 when the file does not exist.
    private static String openStatus(IOException e) {
        return e instanceof NoSuchFileException ? FILE_NOT_FOUND : IO_ERROR;
    }

    // Replaces loading a KSDS: one record per line, held in key order; a duplicate key fails the load, as REPRO would.
    private static TreeMap<String, String> loadByKey(Path file, int length, int keyLength) throws IOException {
        TreeMap<String, String> byKey = new TreeMap<>();
        for (String line : Files.readAllLines(file, StandardCharsets.ISO_8859_1)) {
            String rec = Records.pad(line, length);
            if (byKey.putIfAbsent(rec.substring(0, keyLength), rec) != null) {
                throw new IOException("duplicate key " + rec.substring(0, keyLength) + " in " + file);
            }
        }
        return byKey;
    }
}
