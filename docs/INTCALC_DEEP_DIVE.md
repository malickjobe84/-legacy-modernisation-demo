# INTCALC and CBACT04C: interest calculation deep dive

- **Job:** `app/jcl/INTCALC.jcl`, one step (`STEP15`) that runs program `CBACT04C` with `PARM='2022071800'`
- **Program:** `app/cbl/CBACT04C.cbl` (652 lines). All line numbers below refer to this file
- **Where it runs:** step 4 of the nightly cycle, after `POSTTRAN` and before `TRANBKP` and `COMBTRAN` (see [SYSTEM_OVERVIEW.md](SYSTEM_OVERVIEW.md))

## 1. What it does

INTCALC charges one month of interest. It reads every category balance, which is what an account owes for one kind of spending, such as purchases or cash advances. For each balance it finds the account's interest-rate group and looks up the yearly rate for that kind of spending. If the group has no rate, it uses the `DEFAULT` group. Monthly interest is balance × yearly rate ÷ 1200. The cents are cut off, not rounded. Each charge is written as a new interest transaction to a separate file, which a later job merges into the transaction history. When it moves on from an account, it adds that account's total interest to the current balance and sets the cycle credit and debit totals to zero. Any file error stops the job.

## 2. Input and output files

Dataset names are shown without their high-level qualifier (HLQ). "FD lines" is where the program declares the raw record. "Copybook" is the layout the program actually works with: every `READ ... INTO` and `WRITE ... FROM` moves data between the two.

| DD name | Dataset | Direction and access | Copybook (record) | Key | Record layout (bytes) |
|---|---|---|---|---|---|
| `TCATBALF` | `TCATBALF.VSAM.KSDS` | **Input.** Read from start to end in key order (lines 28–32, 236, 326) | `CVTRA01Y` (`TRAN-CAT-BAL-RECORD`), COPY at line 97. FD lines 61–67 | `TRANCAT-ACCT-ID` + `TRANCAT-TYPE-CD` + `TRANCAT-CD` | 50 bytes: `TRANCAT-ACCT-ID` 9(11) · `TRANCAT-TYPE-CD` X(2) · `TRANCAT-CD` 9(4) · `TRAN-CAT-BAL` S9(9)V99 · filler X(22) |
| `XREFFILE` | `CARDXREF.VSAM.KSDS` | **Input.** Random read by alternate key (lines 34–39, 254, 394–395) | `CVACT03Y` (`CARD-XREF-RECORD`), COPY at line 102. FD lines 69–74 | Primary `XREF-CARD-NUM`. Alternate `XREF-ACCT-ID` | 50 bytes: `XREF-CARD-NUM` X(16) · `XREF-CUST-ID` 9(9) · `XREF-ACCT-ID` 9(11) · filler X(14) |
| `XREFFIL1` | `CARDXREF.VSAM.AIX.PATH` | **Input.** The path the system uses to read `XREFFILE` by account ID. It is not named in the COBOL. The runtime finds it by taking the first 7 characters of the DD name `XREFFILE` and adding `1` | (same as above) | `XREF-ACCT-ID` (offset 25, length 11, not unique) | (same as above) |
| `ACCTFILE` | `ACCTDATA.VSAM.KSDS` | **Input and output.** Random read, then rewrite in place (lines 41–45, 291, 373, 356) | `CVACT01Y` (`ACCOUNT-RECORD`), COPY at line 112. FD lines 84–87 | `ACCT-ID` | 300 bytes: `ACCT-ID` 9(11) · `ACCT-ACTIVE-STATUS` X(1) · `ACCT-CURR-BAL` S9(10)V99 · `ACCT-CREDIT-LIMIT` S9(10)V99 · `ACCT-CASH-CREDIT-LIMIT` S9(10)V99 · `ACCT-OPEN-DATE` X(10) · `ACCT-EXPIRAION-DATE` X(10) · `ACCT-REISSUE-DATE` X(10) · `ACCT-CURR-CYC-CREDIT` S9(10)V99 · `ACCT-CURR-CYC-DEBIT` S9(10)V99 · `ACCT-ADDR-ZIP` X(10) · `ACCT-GROUP-ID` X(10) · filler X(178) |
| `DISCGRP` | `DISCGRP.VSAM.KSDS` | **Input.** Random read (lines 47–51, 272, 416, 444) | `CVTRA02Y` (`DIS-GROUP-RECORD`), COPY at line 107. FD lines 76–82 | `DIS-ACCT-GROUP-ID` + `DIS-TRAN-TYPE-CD` + `DIS-TRAN-CAT-CD` | 50 bytes: `DIS-ACCT-GROUP-ID` X(10) · `DIS-TRAN-TYPE-CD` X(2) · `DIS-TRAN-CAT-CD` 9(4) · `DIS-INT-RATE` S9(4)V99 · filler X(28) |
| `TRANSACT` | `SYSTRAN(+1)`, a new generation each run, fixed 350-byte records, deleted if the step fails | **Output.** Written in sequence (lines 53–56, 309, 500) | `CVTRA05Y` (`TRAN-RECORD`), COPY at line 117. FD lines 89–92 | none (sequential). `COMBTRAN` later sorts by `TRAN-ID` | 350 bytes: `TRAN-ID` X(16) · `TRAN-TYPE-CD` X(2) · `TRAN-CAT-CD` 9(4) · `TRAN-SOURCE` X(10) · `TRAN-DESC` X(100) · `TRAN-AMT` S9(9)V99 · `TRAN-MERCHANT-ID` 9(9) · `TRAN-MERCHANT-NAME` X(50) · `TRAN-MERCHANT-CITY` X(50) · `TRAN-MERCHANT-ZIP` X(10) · `TRAN-CARD-NUM` X(16) · `TRAN-ORIG-TS` X(26) · `TRAN-PROC-TS` X(26) · filler X(20) |
| `PARM` | `PARM='2022071800'` on the `EXEC` statement | **Input.** Passed to the program (lines 175–178, 180) | `EXTERNAL-PARMS` (in the program, not a copybook) | — | `PARM-LENGTH` binary S9(4) · `PARM-DATE` X(10) |
| `SYSOUT` / `SYSPRINT` | job log | **Output.** Every `DISPLAY` | — | — | Free-text log lines |

How to read the formats: `9(11)` is an 11-digit unsigned number, `X(10)` is 10 characters, and `S9(10)V99` is a signed number with 10 digits, an implied decimal point and 2 decimals. Numbers are stored as zoned decimal text, with the sign in the last digit.

## 3. Business rules

Each rule names the COBOL paragraph and the lines that implement it.

1. **The run is driven by the category balance file, read in key order from first record to last.** One loop handles one balance record per pass. The loop ends when the read returns status `10` (end of file). Any other bad status stops the job. *Main procedure, lines 188–222; `1000-TCATBALF-GET-NEXT`, lines 325–348 (end of file at lines 330–331 and 339–340, error at 341–345).*
2. **Records for the same account are handled as a group.** The file key starts with the account ID, so one account's balances are next to each other. A new account starts when the account ID differs from the previous record's (`WS-LAST-ACCT-NUM`). At that point the running interest total is reset to zero, and the account and card records are read once for the whole group. *Main procedure, lines 194–206 (reset at line 200).*
3. **The previous account is updated when a new account starts.** The first record of the run has no previous account, so no update happens then (`WS-FIRST-TIME`). *Main procedure, lines 195–199.*
4. **The account must exist.** The program reads the account master by account ID. If it is missing, it logs `ACCOUNT NOT FOUND` and stops the job. *`1100-GET-ACCT-DATA`, lines 372–391 (read at 373–376, stop at 383–390).*
5. **The account must have a card cross-reference.** The program reads the cross-reference by account ID through the alternate index. It uses the card number on the record that comes back. If none is found, it logs `ACCOUNT NOT FOUND` and stops the job. *`1110-GET-XREF-DATA`, lines 393–413 (read at 394–398, stop at 405–412).*
6. **The interest rate is looked up by account group + transaction type + transaction category.** The account group comes from `ACCT-GROUP-ID` on the account. Type and category come from the balance record. *Main procedure, lines 210–213; `1200-GET-INTEREST-RATE`, line 416.*
7. **If no rate exists for the account's group, the `DEFAULT` group is used for the same type and category.** A "record not found" result (status `23`) is not an error. The program logs `DISCLOSURE GROUP RECORD MISSING` and `TRY WITH DEFAULT GROUP CODE`, replaces the group with `DEFAULT`, and reads again. *`1200-GET-INTEREST-RATE`, lines 417–420 (messages), 422–423 (`23` accepted), 436–439 (switch to `DEFAULT`); `1200-A-GET-DEFAULT-INT-RATE`, line 444 (second read).*
8. **If the `DEFAULT` rate is also missing, the job stops.** Only status `00` is accepted on the second read. *`1200-A-GET-DEFAULT-INT-RATE`, lines 443–460 (check at 446–450, stop at 452–459).*
9. **Any other error reading the rate file stops the job.** *`1200-GET-INTEREST-RATE`, lines 422–435.*
10. **A zero rate means no interest and no transaction.** Only the rate is checked, not the balance. A zero balance with a non-zero rate still produces a 0.00 interest transaction. *Main procedure, lines 214–217.*
11. **Monthly interest = category balance × yearly rate ÷ 1200.** The rate is a yearly percentage (15.00 means 15%). Dividing by 1200 is dividing by 100 for the percentage and by 12 for one month. Every run is treated as exactly one month, with no day count. *`1300-COMPUTE-INTEREST`, lines 464–465.*
12. **The result is cut off at 2 decimals, not rounded.** The `COMPUTE` has no `ROUNDED` word, and the result field `WS-MONTHLY-INT` has two decimals. COBOL drops the extra digits. *`1300-COMPUTE-INTEREST`, lines 464–465; field at line 167.* See section 4.4.
13. **Interest is added up per account.** Each category's interest, already cut off, is added to the account's running total. *`1300-COMPUTE-INTEREST`, line 467; field at line 168.*
14. **Each interest charge becomes one transaction record.** The program writes one record for each category that has a non-zero rate. *`1300-COMPUTE-INTEREST`, line 468; `1300-B-WRITE-TX`, lines 473–515.* The fields are filled like this:
    - **Transaction ID** = the 10-character job parameter + a 6-digit counter that starts at 000001 in each run. *Lines 474–480; counter at line 173.*
    - **Type** `01` and **category** `0005`. In the sample code tables these mean "Purchase" and "Interest Amount". *Lines 482–483.*
    - **Source** `System`. *Line 484.*
    - **Description** `Int. for a/c ` followed by the 11-digit account ID. *Lines 485–489.*
    - **Amount** = that category's monthly interest. *Line 490.*
    - **Merchant ID** zero; **merchant name, city and ZIP** blank. *Lines 491–494.*
    - **Card number** = the card from the cross-reference (rule 5). *Line 495.*
    - **Original and processing timestamps** are both the current date and time when the record is written. *Lines 496–498; `Z-GET-DB2-FORMAT-TIMESTAMP`, lines 613–626.*
    - If the write fails, the job stops. *Lines 500–514.*
15. **Account update: add the interest to the balance and reset the cycle totals.** The account's total interest is added to `ACCT-CURR-BAL`. `ACCT-CURR-CYC-CREDIT` and `ACCT-CURR-CYC-DEBIT` are set to zero, even when the interest was zero. The record is then rewritten. If the rewrite fails, the job stops. *`1050-UPDATE-ACCOUNT`, lines 350–370 (add at 352, resets at 353–354, rewrite at 356, stop at 362–369).*
16. **The last account in the file is never updated.** The code meant to update it at end of file (lines 219–220) cannot run. The loop condition at line 188 is checked first, and it exits as soon as line 340 sets the end-of-file flag. The last account still gets its interest transactions, but its balance and cycle totals are not changed. *Main procedure, lines 188–222.* See section 4.1.
17. **Account status, expiry date and credit limit are not checked.** Interest is charged on every account in the balance file, whatever its status. *`1100-GET-ACCT-DATA`, lines 372–391, reads the account. Nothing between lines 188–222 tests `ACCT-ACTIVE-STATUS` or the dates.*
18. **The category balances are not changed.** The balance file is opened read-only, so the interest is not added to any category balance. *`0000-TCATBALF-OPEN`, line 236.*
19. **Files are opened at the start and closed at the end. A failure on any open or close stops the job.** The account file is opened for update and the transaction file for output. *Lines 182–186 and 224–228; open paragraphs at lines 234–323 (account `OPEN I-O` at 291, transaction `OPEN OUTPUT` at 309); close paragraphs at lines 522–611.*
20. **Every stop works the same way.** The program logs a message and the 4-digit file status, then ends with abend code 999. *`9910-DISPLAY-IO-STATUS`, lines 635–648; `9999-ABEND-PROGRAM`, lines 628–632.*
21. **Every balance record is written to the job log.** This includes the account ID and balance. *Main procedure, line 193.*

## 4. Decisions for the modernisation team

### 4.1 Unfinished or broken code

| Item | Lines | What it means | Decision needed |
|---|---|---|---|
| `1400-COMPUTE-FEES` contains only `* To be implemented` but is still called for every charged category | 216, 518–520 | No fees are charged | Leave fees out, or define the fee rules first |
| The end-of-file account update cannot run, so the last account is never updated (rule 16) | 188, 219–220, 340 | The last account's balance misses its interest, while its interest transaction is still written. The two no longer agree | Copy the current behaviour for parallel runs, or fix it and accept a known difference |
| `WS-RECORD-COUNT` is counted but never shown | 172, 192 | No control total for the run | Add record counts and interest totals to the log for reconciliation |
| `PARM-LENGTH` is never checked | 177 | If the parameter is missing or shorter than 10 characters, the transaction ID gets whatever is in memory | Validate the run date |
| Commented-out debug `DISPLAY` lines | 207–209, 625 | No effect | Drop them |
| No restart or rerun protection | whole program | Account rewrites (line 356) are saved as they happen. If the job fails, the JCL deletes `SYSTRAN(+1)` (`DISP=(NEW,CATLG,DELETE)`), so accounts can have the interest added with no matching transaction. A rerun after success charges interest again, because nothing marks the month as done (rule 18) | Add a commit boundary, an idempotency key per run, or a run-control record |
| The alternate key is declared without `WITH DUPLICATES`, but `XREFFILE.jcl` defines the index `NONUNIQUEKEY` | 38 | Every sample account has exactly one card, so an account with several cards has never been tested | Decide which card gets the interest transaction when an account has several |

### 4.2 Copy-paste mistakes

| Lines | What the code says | What it should say |
|---|---|---|
| 281 | `ERROR OPENING DALY REJECTS FILE` when opening the **disclosure group** file. The text was copied from the posting program | `ERROR OPENING DISCLOSURE GROUP FILE` |
| 342 | `ERROR READING TRANSACTION CATEGORY FILE` | It reads the transaction category **balance** file |
| 351 | Comment: `Update the balances in account record to reflect posted trans.` | It adds interest. Nothing is posted |
| 397 | `ACCOUNT NOT FOUND` when the **cross-reference** read fails | The same text as line 375, so the log cannot tell the two failures apart |
| 87, 92 | `FD-ACCT-DATA` is used as a field name in both the account and the transaction file definitions | Different names. The transaction one is not account data |
| 67 | `FD-FD-TRAN-CAT-DATA` | The prefix is doubled |
| 72 vs `CVACT03Y` | `FD-XREF-CUST-NUM` in the program, `XREF-CUST-ID` in the copybook | One name |
| 141–165, 613 | Timestamp fields are named `DB2-...` in a program with no database | A neutral name |
| 148, 164, 621 | `COB-MIL` / `DB2-MIL` say milliseconds, but these 2 digits are hundredths of a second | The real precision. See 4.3 |

### 4.3 Fields that change every run

| Field | Lines | Why it changes | Effect |
|---|---|---|---|
| `TRAN-ORIG-TS`, `TRAN-PROC-TS` | 496–498, 613–626 | The clock time when each record is written, not the business date. The format is `YYYY-MM-DD-HH.MM.SS.hh0000`: two real digits for hundredths of a second, then `0000` hard-coded | Leave them out of record-by-record comparisons between the old and new systems, or compare only the date part. `TRAN-PROC-TS` is also the alternate-index key that `TRANIDX` builds on the transaction file, so its format matters downstream |
| `TRAN-ID` | 474–480 | The run parameter + a counter. The JCL hard-codes `PARM='2022071800'`, so every run with that JCL produces the **same** IDs (`2022071800000001`, …) | IDs repeat across runs and would clash when `COMBTRAN` loads them into the transaction file, which is keyed by `TRAN-ID`. Decide on a unique ID scheme and where the run date comes from |
| Counter limit | 173, 474 | 6 digits with no overflow check | After 999,999 charges in one run the counter wraps to 000000 and IDs repeat within the run |
| Unset bytes in the output record | 485–489, 117 | `TRAN-RECORD` is never cleared. `TRAN-DESC` gets 24 characters, and the other 76 characters and the 20-byte filler keep whatever was in memory | Decide whether the new system writes spaces, and leave these bytes out of comparisons |
| Job log | 193, 418–419 | Prints every balance record and every `DEFAULT` fallback | Decide whether account numbers and balances may appear in logs |

### 4.4 Rounding and cut-off of amounts

- **Interest is cut off, not rounded.** Lines 464–465 have no `ROUNDED`. COBOL keeps 2 decimals and drops the rest, towards zero. Example: a balance of 333.33 at 15.00% gives 333.33 × 15.00 ÷ 1200 = 4.166625. The program stores **4.16**; rounding would give 4.17. A balance of −333.33 gives **−4.16**.
- **It is cut off per category, then added up.** The account total (line 467) is the sum of amounts that were already cut off. It is not the total balance × rate cut off once, so the two methods can differ by a cent per category.
- **Intermediate precision is set by the compiler.** The program does not say how many decimals the multiply-then-divide keeps. A port should use exact decimal arithmetic, multiply before dividing, and cut off to 2 decimals towards zero, then check this against the existing output.
- **There is no overflow check.** No `ON SIZE ERROR` appears on line 464, 467 or 352. A result larger than `S9(9)V99` (`WS-MONTHLY-INT`, `WS-TOTAL-INT`, `TRAN-AMT`) or `S9(10)V99` (`ACCT-CURR-BAL`) loses its leading digits without warning. Decide whether the new system should fail instead.
- **Negative balances produce negative interest.** A credit balance in a category produces a negative interest transaction, which credits the customer. Lines 464–465 do not check the sign, and line 214 checks only the rate. Decide whether this is intended.
- **The rate has 2 decimals** (`DIS-INT-RATE S9(4)V99`), so rates such as 15.995% cannot be stored.

### 4.5 Findings in the sample data

- `ACCT-GROUP-ID` (bytes 113–122) is blank on all 50 sample accounts in both `app/data/ASCII/acctdata.txt` and the EBCDIC file. The value `A000000000` appears in the ZIP field (bytes 103–112) instead. So with the sample data, every rate lookup misses and falls back to `DEFAULT` (rule 7). The result is the same only because `A000000000` and `DEFAULT` both have 15.00% for type `01`, category `0001`.
- All 50 sample category balances are 0.00 (type `01`, category `0001`). On freshly loaded data, without `POSTTRAN` first, INTCALC writes 50 interest transactions of 0.00 (rule 10).
