#!/usr/bin/env python3
"""Build CBACT04C test input (fixed-width ASCII text) for one scenario.

Input = the repo sample data in app/data/ASCII plus the hand-written
test cases below. Signed zoned-decimal fields use the same trailing
overpunch encoding as the sample files ('{'=+0, 'A'..'I'=+1..9,
'}'=-0, 'J'..'R'=-1..9).

Usage: make_inputs.py <scenario> <out_dir>
"""
import sys
from decimal import Decimal
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SAMPLE = ROOT / "app" / "data" / "ASCII"

POS = "{ABCDEFGHI"
NEG = "}JKLMNOPQR"


def zoned(value, int_digits, dec_digits=2):
    """PIC S9(int_digits)V9(dec_digits) DISPLAY with trailing overpunch."""
    v = Decimal(value)
    cents = int((abs(v) * (10 ** dec_digits)).to_integral_exact())
    digits = str(cents).zfill(int_digits + dec_digits)
    assert len(digits) == int_digits + dec_digits, (value, int_digits)
    table = NEG if v < 0 else POS
    return digits[:-1] + table[int(digits[-1])]


def fixed(text, width):
    assert len(text) <= width, (text, width)
    return text.ljust(width)


def acct_rec(acct_id, group, bal, cyc_credit="0", cyc_debit="0",
             credit_limit="5000.00", cash_limit="1500.00"):
    rec = (f"{acct_id:011d}" + "Y"
           + zoned(bal, 10) + zoned(credit_limit, 10) + zoned(cash_limit, 10)
           + "2020-01-01" + "2030-01-01" + "2025-01-01"
           + zoned(cyc_credit, 10) + zoned(cyc_debit, 10)
           + fixed("12345", 10) + fixed(group, 10))
    return fixed(rec, 300)


def xref_rec(acct_id):
    return f"{9999000000000000 + acct_id:016d}{acct_id:09d}{acct_id:011d}"


def tcat_rec(acct_id, type_cd, cat_cd, bal):
    return (f"{acct_id:011d}{type_cd}{cat_cd:04d}" + zoned(bal, 9)
            + "0" * 22)


def disc_rec(group, type_cd, cat_cd, rate):
    return fixed(group, 10) + f"{type_cd}{cat_cd:04d}" + zoned(rate, 4) + "0" * 28


# --- Test cases ------------------------------------------------------------
# Each account: (acct_id, group, acct fields, [(type, cat, tcat balance)])
# Rates come from the sample disclosure groups (A000000000, DEFAULT,
# ZEROAPR) or from the extra groups in EXTRA_DISCGRP.

EXTRA_DISCGRP = [
    ("PARTIAL", "01", 1, "10.00"),    # only 01/0001; others fall back
    ("HIGHAPR", "01", 1, "9999.99"),  # max rate -> monthly interest overflow
    ("ODDRATE", "01", 1, "0.01"),
    ("ODDRATE", "01", 2, "17.99"),
    ("ODDRATE", "01", 3, "19.99"),
]

MAIN_CASES = [
    # 101 rate zero: ZEROAPR group -> no transaction; account still rewritten
    (101, "ZEROAPR", dict(bal="500.00", cyc_credit="12.34", cyc_debit="56.78"),
     [("01", 1, "1000.00")]),
    # 102 disclosure group missing -> DEFAULT group rates
    (102, "NOGROUP", dict(bal="100.00", cyc_credit="10.00", cyc_debit="20.00"),
     [("01", 1, "1200.00"), ("01", 2, "1200.00")]),
    # 103 several categories on one account, incl. zero-rate categories
    (103, "A000000000", dict(bal="1000.00", cyc_credit="1.00", cyc_debit="2.00"),
     [("01", 1, "1000.00"), ("01", 2, "2000.00"), ("01", 3, "3000.00"),
      ("02", 1, "4000.00"), ("03", 2, "500.00"), ("04", 3, "600.00"),
      ("05", 1, "700.00"), ("06", 2, "800.00"), ("07", 1, "900.00")]),
    # 104 group exists but lacks some categories -> per-category DEFAULT fallback
    (104, "PARTIAL", dict(bal="0.00"),
     [("01", 1, "1200.00"), ("01", 2, "1200.00"), ("02", 1, "1200.00")]),
    # 105 zero balance with non-zero rate -> 0.00 transaction
    (105, "A000000000", dict(bal="250.00"),
     [("01", 1, "0.00")]),
    # 106 negative balances (credit balances) and negative account balance
    (106, "A000000000", dict(bal="-50.00", cyc_credit="5.00"),
     [("01", 1, "-1234.56"), ("01", 2, "-999.99"), ("01", 3, "-79.99")]),
    # 107 very large category balances (max PIC S9(9)V99)
    (107, "A000000000", dict(bal="0.00", credit_limit="9999999999.99"),
     [("01", 1, "999999999.99"), ("01", 2, "999999999.99"),
      ("01", 3, "-999999999.99")]),
    # 108 account balance at max PIC S9(10)V99 + interest -> overflow
    (108, "A000000000", dict(bal="9999999999.99"),
     [("01", 1, "1200.00")]),
    # 109 monthly interest larger than PIC S9(9)V99 (rate 9999.99)
    (109, "HIGHAPR", dict(bal="0.00"),
     [("01", 1, "999999999.99")]),
    # 110 amounts where rounding vs truncation matters
    (110, "ODDRATE", dict(bal="0.00"),
     [("01", 1, "5999.99"),    # *0.01/1200  = 0.0499999 -> trunc 0.04, round 0.05
      ("01", 2, "79.99"),      # *17.99/1200 = 1.1991834 -> trunc 1.19, round 1.20
      ("01", 3, "0.47"),       # *19.99/1200 = 0.0078294 -> trunc 0.00, round 0.01
      ("01", 4, "0.99")]),     # DEFAULT 25  = 0.020625  -> 0.02 either way
    # 111 account with no category balances -> must be left untouched
    (111, "A000000000", dict(bal="123.45", cyc_credit="7.00", cyc_debit="8.00"),
     []),
]

ABEND_CASES = [
    # 201 group missing AND DEFAULT has no 01/0005 -> program abends (U999)
    (201, "NOGROUP", dict(bal="100.00"), [("01", 5, "1000.00")]),
]


def sample_lines(name):
    text = (SAMPLE / name).read_text(encoding="ascii")
    return [l.rstrip("\r") for l in text.split("\n") if l.strip("\r")]


def build(cases, include_sample_master):
    accts, xrefs, tcats = [], [], []
    discs = sample_lines("discgrp.txt") + [disc_rec(*d) for d in EXTRA_DISCGRP]
    if include_sample_master:
        accts += sample_lines("acctdata.txt")
        xrefs += sample_lines("cardxref.txt")
        tcats += sample_lines("tcatbal.txt")
    for acct_id, group, fields, cats in cases:
        accts.append(acct_rec(acct_id, group, **fields))
        xrefs.append(xref_rec(acct_id))
        tcats += [tcat_rec(acct_id, t, c, b) for t, c, b in cats]
    return {"acctdata.txt": accts, "cardxref.txt": xrefs,
            "discgrp.txt": discs, "tcatbal.txt": tcats}


SCENARIOS = {
    "main": lambda: build(MAIN_CASES, include_sample_master=True),
    "abend_default_missing": lambda: build(ABEND_CASES, include_sample_master=False),
}


def main():
    scenario, out_dir = sys.argv[1], Path(sys.argv[2])
    out_dir.mkdir(parents=True, exist_ok=True)
    for name, lines in SCENARIOS[scenario]().items():
        (out_dir / name).write_text("".join(l + "\n" for l in lines), encoding="ascii")


if __name__ == "__main__":
    main()
