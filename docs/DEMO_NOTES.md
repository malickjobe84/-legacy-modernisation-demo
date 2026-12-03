# CBACT04C COBOL → Java: numbers for the demo

All numbers below come from running `scripts/run_cobol.sh --check` and
`scripts/run_java.sh` on this branch.

| What | Number |
|---|---|
| COBOL lines converted | 652 lines in `app/cbl/CBACT04C.cbl` (552 without comments and blank lines), 23 paragraphs |
| Java lines written | 835 production lines in `java/src/main` (10 classes), 1,187 test lines in `java/src/test`, 61 in `java/pom.xml` |
| Test cases | 75 JUnit test cases: 52 business-rule cases (rules 1–21 and section 4.4 of `INTCALC_DEEP_DIVE.md`), 7 decision cases, 14 zoned-decimal cases, 2 golden-master equivalence cases |
| Accounts compared | 62 account records (61 in `main`, 1 in `abend_default_missing`) |
| Records compared | 136 output records (74 interest transactions + 62 account records), 1,842 fields one by one, plus 197 job-log lines and 2 return codes |
| Differences | 0 (only `TRAN-ORIG-TS` and `TRAN-PROC-TS` are masked) |

## Three most interesting findings

1. The last account in the balance file never gets its interest added to its balance, because the end-of-file update can't run, yet its interest transaction is still written.
2. Nothing checks for overflow, so an account at 9,999,999,999.99 that earns 15.00 interest ends up with a balance of 14.99.
3. All 50 sample accounts hold their rate group in the ZIP code columns, so every rate lookup silently falls back to the `DEFAULT` group.
