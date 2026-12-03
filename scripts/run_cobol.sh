#!/usr/bin/env bash
# Build CBACT04C with GnuCOBOL, run every harness scenario from scratch and
# regenerate the golden master under harness/expected/.
#
#   scripts/run_cobol.sh            # rebuild + regenerate harness/expected
#   scripts/run_cobol.sh --check    # same, then fail if expected/ changed
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
HARNESS="$ROOT/harness"
BUILD="$HARNESS/build"
EXPECTED="$HARNESS/expected"
RUN_PARM="2022071800"                      # PARM= from app/jcl/INTCALC.jcl
SCENARIOS=(main abend_default_missing)
COBFLAGS=(-std=ibm -fsign=EBCDIC -I "$ROOT/app/cpy")

if ! command -v cobc >/dev/null 2>&1; then
  echo "cobc not found; installing gnucobol3 via apt-get" >&2
  SUDO=""; [ "$(id -u)" -ne 0 ] && SUDO="sudo"
  $SUDO apt-get update -qq
  DEBIAN_FRONTEND=noninteractive $SUDO apt-get install -y -qq gnucobol3
fi
cobc --version | head -1

# --- build -----------------------------------------------------------------
rm -rf "$BUILD"
mkdir -p "$BUILD/bin"
cobc -m "${COBFLAGS[@]}" -o "$BUILD/bin/CBACT04C.so" "$ROOT/app/cbl/CBACT04C.cbl"
cobc -m "${COBFLAGS[@]}" -o "$BUILD/bin/CEE3ABD.so"  "$HARNESS/src/CEE3ABD.cbl"
for prog in RUNINTC LOADDATA DUMPDATA; do
  cobc -x "${COBFLAGS[@]}" -o "$BUILD/bin/$prog" "$HARNESS/src/$prog.cbl"
done
export COB_LIBRARY_PATH="$BUILD/bin"

count_lines() { if [ -f "$1" ]; then wc -l < "$1" | tr -d ' '; else echo 0; fi; }

# --- run -------------------------------------------------------------------
run_scenario() {
  local name="$1"
  local work="$BUILD/$name" out="$EXPECTED/$name"
  rm -rf "$out"; mkdir -p "$work" "$out/input"

  python3 "$HARNESS/testdata/make_inputs.py" "$name" "$out/input"

  # DD statements -> environment variables (GnuCOBOL resolves ASSIGN names
  # via DD_<name>).
  export DD_TCATIN="$out/input/tcatbal.txt"  DD_XREFIN="$out/input/cardxref.txt"
  export DD_DISCIN="$out/input/discgrp.txt"  DD_ACCTIN="$out/input/acctdata.txt"
  export DD_TCATBALF="$work/TCATBALF.dat"    DD_XREFFILE="$work/XREFFILE.dat"
  export DD_DISCGRP="$work/DISCGRP.dat"      DD_ACCTFILE="$work/ACCTFILE.dat"
  export DD_TRANSACT="$work/TRANSACT.dat"
  export DD_TRANRAW="$out/transactions.txt"  DD_TRANDEC="$out/transactions_decoded.txt"
  export DD_ACCTRAW="$out/accounts.txt"      DD_ACCTDEC="$out/accounts_decoded.txt"

  "$BUILD/bin/LOADDATA" > "$work/load.log"

  local rc=0
  "$BUILD/bin/RUNINTC" "$RUN_PARM" > "$work/sysout.txt" 2>&1 || rc=$?
  { cat "$work/sysout.txt"; echo "RETURN CODE: $rc"; } > "$out/sysout.txt"

  if [ -f "$DD_TRANSACT" ] || [ "$rc" -eq 0 ]; then
    "$BUILD/bin/DUMPDATA" > "$work/dump.log"
    if grep -q "UNEXPECTED TIMESTAMP" "$work/dump.log"; then
      cat "$work/dump.log" >&2; exit 1
    fi
  fi
  echo "scenario $name: rc=$rc, $(count_lines "$out/transactions.txt") transactions," \
       "$(count_lines "$out/accounts.txt") account records"
}

CHECK=0
if [ "${1:-}" = "--check" ]; then
  CHECK=1
  BASELINE="$(mktemp -d)"
  cp -a "$EXPECTED" "$BASELINE/expected"
fi

for s in "${SCENARIOS[@]}"; do run_scenario "$s"; done

if [ "$CHECK" -eq 1 ]; then
  if ! diff -ru "$BASELINE/expected" "$EXPECTED"; then
    rm -rf "$BUILD/regenerated"
    mv "$EXPECTED" "$BUILD/regenerated"
    cp -a "$BASELINE/expected" "$EXPECTED"
    echo "FAIL: regenerated golden master differs from committed harness/expected" >&2
    echo "      (committed files restored; regenerated output kept in harness/build/regenerated)" >&2
    exit 1
  fi
  echo "OK: regenerated golden master matches committed harness/expected"
fi
