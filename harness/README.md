# CBACT04C golden-master harness

This harness runs the **unmodified** interest calculator `app/cbl/CBACT04C.cbl`
under GnuCOBOL 3.1.2 and stores what it writes as the golden master for the
Java conversion.

```bash
scripts/run_cobol.sh           # build everything, run all scenarios, rewrite harness/expected/
scripts/run_cobol.sh --check   # same, then fail if the output differs from the committed files (used by CI)
```

The script installs `gnucobol3` with apt if `cobc` is missing. It also needs
`python3`, which builds the input files. CI runs the check in an `ubuntu:22.04`
container; see `.github/workflows/cobol-golden-master.yml`.

Every file under `harness/expected/` is written by the script: the inputs come
from `make_inputs.py`, and the outputs come from running the compiled COBOL and
then unloading the result with `DUMPDATA`. None of the output files is written
by hand.

## Coverage

| Scenario | Accounts | TCATBAL records | XREF records | DISCGRP records | Interest transactions written | Account records in output | Return code |
|---|---|---|---|---|---|---|---|
| `main` | 61 (50 sample + 11 test cases) | 78 (50 sample + 28 test) | 61 | 56 (51 sample + 5 test) | 74 | 61 (60 rewritten, 1 untouched) | 0 |
| `abend_default_missing` | 1 | 1 | 1 | 56 | 0 | 1 (unchanged) | 231 (= U999 mod 256) |
| **Total** | **62** | **79** | **62** | | **74** | **62** | |

Across both scenarios the inputs hold 315 records (256 in `main` and 59 in
`abend_default_missing`). The outputs hold 136 records: 74 transactions and 62
account records.

## Rules → test cases

The task asked for coverage of the rules in `docs/INTCALC_DEEP_DIVE.md`, but
that file is not in this repository. The rules below come from reading
`CBACT04C.cbl` and from the list in the task. Test accounts are numbered
`00000000101` and up so they don't overlap the sample accounts `1`–`50`.

| Rule (CBACT04C paragraph) | Case(s) | Observed result (from the golden master) |
|---|---|---|
| Monthly interest = `TRAN-CAT-BAL * DIS-INT-RATE / 1200` (1300-COMPUTE-INTEREST) | all | e.g. 103: 2000.00 @ 25.00 → 41.66 |
| Rate 0 → no transaction, but the account is still rewritten (main loop `IF DIS-INT-RATE NOT = 0`) | 101 (ZEROAPR), 103 cat 02/0001 + 03/0002, 104 cat 02/0001 | 101: no transaction; balance stays 500.00; cycle credit/debit set to 0 |
| Disclosure group missing (status 23) → reread with group `DEFAULT` and the same type/category (1200-GET-INTEREST-RATE) | 102 (`NOGROUP`), all 50 sample accounts | 102: 1200.00 @ DEFAULT 15.00 → 15.00 and @ 25.00 → 25.00 |
| The fallback is decided per category, not per account | 104 (`PARTIAL` has only 01/0001) | 01/0001 uses PARTIAL 10.00 → 10.00; 01/0002 uses DEFAULT 25.00 → 25.00; 02/0001 uses DEFAULT 0 → skipped |
| DEFAULT also missing → abend U999 through CEE3ABD (1200-A-GET-DEFAULT-INT-RATE) | scenario `abend_default_missing` (201, cat 01/0005) | status 23 is displayed, then ABEND; no transactions and the account is unchanged |
| Several categories on one account: interest is summed into `WS-TOTAL-INT` and the account is rewritten once (1050-UPDATE-ACCOUNT) | 103 (9 categories), 104, 106, 107, 110 | 103: 7 transactions; balance 1000.00 → 1154.16 |
| Rewrite sets `ACCT-CURR-BAL += total` and `CYC-CREDIT = CYC-DEBIT = 0` | 101, 102, 103, 106 | cycle fields are 0 after the run |
| Account with no TCATBAL record is not touched | 111 | balance 123.45 and cycle 7.00/8.00 stay as they were |
| Zero balance with a non-zero rate still writes a 0.00 transaction | 105, all 50 sample accounts | AMT=0.00 |
| Negative (credit) balances give negative interest | 106 | −1234.56@15 → −15.43; −999.99@25 → −20.83; −79.99@25 → −1.66; balance −50.00 → −87.92 |
| Very large balances (maximum `S9(9)V99`) | 107 | 999999999.99@15 → 12499999.99; @25 → 20833333.33; the negative maximum gives −20833333.33 |
| No `ROUNDED`: the result is **truncated** toward zero | 110, 106 | 5999.99@0.01 → 0.04 (rounding would give 0.05); 79.99@17.99 → 1.19 (rounding would give 1.20); 0.47@19.99 → 0.00 (rounding would give 0.01); −79.99@25 → −1.66 (rounding would give −1.67) |
| Overflow of `WS-MONTHLY-INT S9(9)V99` (no `ON SIZE ERROR`) | 109 (`HIGHAPR` rate 9999.99) | 8333324999.91… is stored as **333324999.91** (high-order digit lost) |
| Overflow of `ACCT-CURR-BAL S9(10)V99` (no `ON SIZE ERROR`) | 108 | 9999999999.99 + 15.00 is stored as **14.99** |
| Transaction layout: ID = PARM date + 6-digit sequence; type `01`, category `0005`, source `System`, description `Int. for a/c <acct>`, card from XREF (by alternate key acct id) (1300-B-WRITE-TX) | all | `2022071800000001` … `2022071800000074` |

The two overflow results and the per-category fallback are what this COBOL
does today. The Java version has to reproduce them (or deliberately change
them).

### Findings in the sample data

* In `app/data/ASCII/acctdata.txt`, the group id `A000000000` is in the
  `ACCT-ADDR-ZIP` columns (103–112), and `ACCT-GROUP-ID` (113–122) is blank.
  Because of that, every sample account misses its group and falls back to
  `DEFAULT`. This produces the 50 `DISCLOSURE GROUP RECORD MISSING` lines in
  `main/sysout.txt`.
* Every sample `TCATBAL` balance is 0, so the sample data alone only ever
  produces 0.00 interest. The test cases provide the non-zero coverage.

## Layout

```
harness/
  src/RUNINTC.cbl      driver: emulates EXEC PGM=CBACT04C,PARM='2022071800' and CALLs CBACT04C
  src/CEE3ABD.cbl      stub for the LE abend service
  src/LOADDATA.cbl     loads the text inputs into indexed files (VSAM KSDS equivalents)
  src/DUMPDATA.cbl     unloads TRANSACT and ACCTFILE to text and masks timestamps
  testdata/make_inputs.py   sample data + test cases -> fixed-width input files
  expected/<scenario>/
    input/*.txt                  exact input records fed to the run
    transactions.txt             TRANSACT output, one 350-byte record per line
    transactions_decoded.txt     the same records, one field per label
    accounts.txt                 ACCTFILE after the run, one 300-byte record per line
    accounts_decoded.txt         the same records, one field per label
    sysout.txt                   program DISPLAY output + "RETURN CODE: n"
```

Signed amounts use trailing overpunch in the raw files (`{`/`A`–`I` positive,
`}`/`J`–`R` negative), the same encoding as the sample ASCII data. In the text
files, GnuCOBOL line-sequential output drops trailing spaces from each record.

**Masked fields:** `TRAN-ORIG-TS` and `TRAN-PROC-TS` hold the time of the run
(`FUNCTION CURRENT-DATE`). `DUMPDATA` first checks that each one has the DB2
layout `YYYY-MM-DD-HH.MI.SS.NN0000`, then replaces it with that literal
pattern. If the layout is wrong, the run fails. Nothing else varies between
runs.

## Changes needed to run off-mainframe

**`CBACT04C.cbl` and its copybooks are compiled exactly as they are in
`app/`.** No changed copy of them was needed, so there is none under
`harness/`. Every adaptation is outside the program:

| # | Mainframe | Harness replacement | Why |
|---|---|---|---|
| 1 | `//STEP15 EXEC PGM=CBACT04C,PARM='2022071800'` | `harness/src/RUNINTC.cbl` builds the halfword-length PARM block and does `CALL 'CBACT04C'` | The z/OS PARM linkage has no GnuCOBOL equivalent for a main program |
| 2 | `CALL 'CEE3ABD'` (Language Environment) | `harness/src/CEE3ABD.cbl` stub: prints `USER ABEND U0999`, sets RETURN-CODE to the abend code, `STOP RUN` | LE is not available. The shell sees 999 mod 256 = 231 |
| 3 | DD statements `TCATBALF`, `XREFFILE`, `ACCTFILE`, `DISCGRP`, `TRANSACT` | environment variables `DD_TCATBALF=...` etc. in `run_cobol.sh` | GnuCOBOL resolves `ASSIGN TO <name>` through `DD_<name>`, so the `SELECT`s stay unchanged |
| 4 | VSAM KSDS files (incl. the XREF AIX path) | GnuCOBOL indexed files (Berkeley DB), built by `LOADDATA` with the same primary and alternate keys | No VSAM off-mainframe |
| 5 | EBCDIC zoned decimal | compiled with `-fsign=EBCDIC` so signs are read and written as `{`/`}` overpunch, matching the ASCII sample files | Without it, GnuCOBOL uses ASCII sign nibbles and misreads the sample data |
| 6 | Mainframe COBOL dialect | compiled with `-std=ibm` | GnuCOBOL's dialect setting closest to the mainframe compiler |
| 7 | XREF AIX is `NONUNIQUEKEY` (`app/jcl/XREFFILE.jcl`) | the alternate key is unique, as declared in the program's `SELECT` (no `WITH DUPLICATES`) | GnuCOBOL enforces the key as declared. All sample and test accounts have exactly one card |
| 8 | Abend leaves the files open | GnuCOBOL prints `libcob: warning: implicit CLOSE ...` lines, which are recorded in `abend_default_missing/sysout.txt` | Runtime message only |

## Known limits

* The run date is fixed to `2022071800`, the PARM in `app/jcl/INTCALC.jcl`.
  It only feeds `TRAN-ID`.
* Overflow and truncation results come from GnuCOBOL 3.1.2 with `-std=ibm`.
  The mainframe compiler also truncates high-order digits when there is no
  `ON SIZE ERROR`, but cases 108 and 109 have not been confirmed on a
  mainframe.
* An empty TCATBAL file, or a TCATBAL account with no XREF or ACCT record,
  makes the program abend before or at the first REWRITE. Those paths are not
  part of the golden master.
