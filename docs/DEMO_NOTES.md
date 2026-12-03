# CBACT04C COBOL → Java: numbers for the demo

All numbers below come from running `scripts/run_cobol.sh --check` and
`scripts/run_java.sh` on this branch.

| What | Number |
|---|---|
| COBOL lines converted | 652 lines in `app/cbl/CBACT04C.cbl` (552 without comments and blank lines), 23 paragraphs |
| Java lines written | 832 production lines in `java/src/main` (10 classes), 1,187 test lines in `java/src/test`, 61 in `java/pom.xml` |
| Test cases | 75 JUnit test cases: 52 business-rule cases (rules 1–21 and section 4.4 of `INTCALC_DEEP_DIVE.md`), 7 decision cases, 14 zoned-decimal cases, 2 golden-master equivalence cases |
| Accounts compared | 62 account records (61 in `main`, 1 in `abend_default_missing`) |
| Records compared | 136 output records (74 interest transactions + 62 account records), 1,842 fields one by one, plus 197 job-log lines and 2 return codes |
| Differences | 0 (only `TRAN-ORIG-TS` and `TRAN-PROC-TS` are masked) |

## Three most interesting findings

1. The last account in the balance file never gets its interest added to its balance, because the end-of-file update can't run, yet its interest transaction is still written.
2. Nothing checks for overflow, so an account at 9,999,999,999.99 that earns 15.00 interest ends up with a balance of 14.99.
3. All 50 sample accounts hold their rate group in the ZIP code columns, so every rate lookup silently falls back to the `DEFAULT` group.

## What if we rounded instead of cutting off?

An experiment on a throwaway branch that was never merged (`devin/1796296480-throwaway-round-half-up`) changed one line in `Cbact04c.monthlyInterest` from `RoundingMode.DOWN` to `RoundingMode.HALF_UP`. Then we ran the equivalence test.

| What | Result |
|---|---|
| Records that fail | **11 of 136** (7 of 74 interest transactions, 4 of 62 account records); `abend_default_missing` still matches |
| Fields that differ | 11 of 1,842: `TRAN-AMT` on the 7 transactions, `ACCT-CURR-BAL` on the 4 accounts |
| Size of each difference | Exactly 1 cent each time: 10 records are 0.01 higher, 1 is 0.01 more negative |
| Net effect | Customers are charged 0.05 more across the 7 transactions; balances rise 0.02 net across the 4 accounts |

| Record | COBOL (cut off) | Java (half up) |
|---|---|---|
| Transaction 54, account 103 | 41.66 | 41.67 |
| Transaction 65, account 106 (credit balance) | -1.66 | -1.67 |
| Transaction 66, account 107 | 12,499,999.99 | 12,500,000.00 |
| Transaction 70, account 109 (overflow case) | 333,324,999.91 | 333,324,999.92 |
| Transactions 71–73, account 110 | 0.04 / 1.19 / 0.00 | 0.05 / 1.20 / 0.01 |
| Account 103 balance | 1,154.16 | 1,154.17 |
| Account 106 balance | -87.92 | -87.93 |
| Account 107 balance | 12,499,999.99 | 12,500,000.00 |
| Account 109 balance | 333,324,999.91 | 333,324,999.92 |

Account 110 has 3 differing transactions but no differing balance. It is the last account in the balance file, so the COBOL never updates it (finding 1). Transaction 73 shows that rounding would charge a customer 0.01 where the COBOL charges nothing.

So a one-word change to the rounding fails the equivalence test on 11 records. The test catches a 1-cent difference.
