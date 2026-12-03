#!/usr/bin/env bash
# Build the Java CBACT04C, run its unit and equivalence tests, then run the jar
# on every golden-master scenario and diff its output files with harness/expected/.
#
#   scripts/run_java.sh     # needs Java 21 and Maven; run scripts/run_cobol.sh first to refresh expected/
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EXPECTED="$ROOT/harness/expected"
OUT="$ROOT/java/target/golden"
RUN_PARM="2022071800"                      # PARM= from app/jcl/INTCALC.jcl
SCENARIOS=(main abend_default_missing)
TS_PATTERN='[0-9]{4}-[0-9]{2}-[0-9]{2}-[0-9]{2}\.[0-9]{2}\.[0-9]{2}\.[0-9]{2}0000'
TS_MASK='YYYY-MM-DD-HH.MI.SS.NN0000'

java -version 2>&1 | head -1
mvn -B -q -f "$ROOT/java/pom.xml" clean verify
cat "$ROOT/java/target/equivalence-report.txt"

rm -rf "$OUT"
FAIL=0
for s in "${SCENARIOS[@]}"; do
  in="$EXPECTED/$s/input" work="$OUT/$s"
  mkdir -p "$work"
  cp "$in/acctdata.txt" "$work/accounts.txt"
  rc=0
  java -jar "$ROOT/java/target/cbact04c.jar" PARM="$RUN_PARM" \
       TCATBALF="$in/tcatbal.txt" XREFFILE="$in/cardxref.txt" DISCGRP="$in/discgrp.txt" \
       ACCTFILE="$work/accounts.txt" TRANSACT="$work/transactions.raw" > "$work/sysout.txt" || rc=$?
  echo "RETURN CODE: $rc" >> "$work/sysout.txt"
  # TRAN-ORIG-TS and TRAN-PROC-TS (columns 279-330) are the only fields masked.
  sed -E "s/^(.{278})$TS_PATTERN$TS_PATTERN/\1$TS_MASK$TS_MASK/" "$work/transactions.raw" > "$work/transactions.txt"
  # Lines written by the COBOL harness and runtime, not by CBACT04C itself.
  grep -v -e '^CEE3ABD: ' -e '^libcob: ' "$EXPECTED/$s/sysout.txt" > "$work/sysout.expected.txt"
  for f in transactions.txt accounts.txt; do
    if ! diff -u "$EXPECTED/$s/$f" "$work/$f"; then FAIL=1; fi
  done
  if ! diff -u "$work/sysout.expected.txt" "$work/sysout.txt"; then FAIL=1; fi
  echo "scenario $s: rc=$rc, $(wc -l < "$work/transactions.txt" | tr -d ' ') transactions," \
       "$(wc -l < "$work/accounts.txt" | tr -d ' ') account records"
done

if [ "$FAIL" -ne 0 ]; then
  echo "FAIL: Java output differs from the COBOL golden master" >&2
  exit 1
fi
echo "OK: Java output files are identical to the COBOL golden master (timestamps masked)"
