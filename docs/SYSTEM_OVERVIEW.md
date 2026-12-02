# CardDemo system overview

This guide is for engineers who have not worked with COBOL or mainframes. It explains what CardDemo does, its main parts, and how they connect.

## 1. What the application does

CardDemo is a sample credit-card management system. It contains no real customer data. It handles the usual card work:

- **Online, during the day.** Staff sign on at a terminal screen. They view and update accounts and cards, list and add transactions, pay a bill, request a transaction report, and (admin users only) manage user IDs.
- **Batch, overnight.** A chain of jobs posts the day's card transactions, rejects bad ones, works out monthly interest, merges the results into the transaction history, and prints statements and reports.

Online programs and batch jobs share the same data files. That is why the batch cycle starts by closing the files in the online system and ends by reopening them.

## 2. Mainframe terms in plain English

| Term | What it means | Closest modern equivalent |
|---|---|---|
| **COBOL program** | A compiled program in `app/cbl`. Names starting `CB` are batch programs. Most names starting `CO` are online programs. | A service class or CLI tool |
| **CICS** | The transaction server that runs the online programs and sends screens to users' terminals | An application server plus a web framework |
| **Transaction ID** | A 4-character code a user types to start an online program, for example `CC00` | A URL route |
| **BMS map** | A screen layout (`app/bms`) plus the generated data structure for it (`app/cpy-bms`) | An HTML form and its view model |
| **COMMAREA** | A block of memory handed from one online program to the next. Its layout is in `COCOM01Y` | Session state |
| **JCL job** | A script in `app/jcl` that runs one or more programs and maps logical file names (DD names) to real datasets | A shell script or pipeline step |
| **Copybook** | A shared record layout or code fragment (`app/cpy`) pulled into programs with `COPY` | A shared header file, DTO or schema |
| **VSAM KSDS** | An indexed file of fixed-length records with a unique primary key | A key-value table |
| **Alternate index (AIX) / PATH** | A second index on a VSAM file, for example to find a card by account number | A secondary index |
| **PS / sequential file** | A flat file read from start to end | A CSV or fixed-width file |
| **GDG generation** | A numbered version of a dataset. `(+1)` creates a new version and `(0)` reads the latest one | Timestamped files in a folder |
| **`PIC S9(09)V99`** | A signed number with 9 digits before an implied decimal point and 2 after. The decimal point is not stored | `DECIMAL(11,2)` |

Dataset names in the JCL all start with the same high-level qualifier (HLQ). This guide leaves that prefix out, so `<HLQ>.ACCTDATA.VSAM.KSDS` is shown as `ACCTDATA.VSAM.KSDS`.

## 3. Repository layout

| Folder | Contents |
|---|---|
| `app/cbl` | 31 COBOL programs: 17 online, 12 batch (`CB*`), plus 2 utilities (`COBSWAIT`, `CSUTLDTC`) |
| `app/cpy` | 30 copybooks: record layouts and shared code |
| `app/bms`, `app/cpy-bms` | 17 screen maps and their generated copybooks |
| `app/jcl` | Batch jobs: file setup, data loads, the nightly cycle, reports, utilities |
| `app/proc` | Reusable JCL procedures (`REPROC` copies a VSAM file; `TRANREPT` runs the report) |
| `app/csd` | CICS definitions: which transaction ID runs which program, and which online file name points to which dataset |
| `app/data/ASCII`, `app/data/EBCDIC` | Sample data in readable text and in mainframe encoding |
| `app/scheduler` | Scheduler definitions for the batch cycle |
| `app/catlg` | A listing of the datasets in the catalog |
| `app/asm`, `app/maclib`, `app/ctl` | Two small assembler routines (date formatting, wait), their macros, and a sort control card |
| `app/app-authorization-ims-db2-mq` | Optional module: card authorisations using IMS DB, DB2 and MQ |
| `app/app-transaction-type-db2` | Optional module: transaction-type maintenance using DB2 |
| `app/app-vsam-mq` | Optional module: account data requests and replies over MQ |
| `scripts` | Shell scripts that submit the batch jobs in order |

## 4. Online programs (CICS)

A user starts at sign-on (`CC00`). The sign-on program checks the user ID and password in the user security file. Regular users then go to the main menu and admin users go to the admin menu. Each menu option starts another program with `XCTL` (transfer control) and passes the shared COMMAREA (`COCOM01Y`). Every screen program is *pseudo-conversational*: it sends a screen, ends, and is started again when the user presses a key. The state in between is kept in the COMMAREA.

| Transaction | Program | What it does | Online files used |
|---|---|---|---|
| `CC00` | `COSGN00C` | Sign on and route to the user or admin menu | `USRSEC` |
| `CM00` | `COMEN01C` | Main menu for regular users. Options are listed in `COMEN02Y` | `USRSEC` |
| `CA00` | `COADM01C` | Admin menu. Options are listed in `COADM02Y` | `USRSEC` |
| `CAVW` | `COACTVWC` | View an account and its customer | `ACCTDAT`, `CUSTDAT`, `CARDDAT`, `CARDAIX`, `CXACAIX` |
| `CAUP` | `COACTUPC` | Update an account and its customer, with field validation | `ACCTDAT`, `CUSTDAT`, `CARDDAT`, `CARDAIX`, `CXACAIX` |
| `CCLI` | `COCRDLIC` | List cards, either all cards (admin) or one account's cards | `CARDDAT`, `CARDAIX` |
| `CCDL` | `COCRDSLC` | View one card | `CARDDAT`, `CARDAIX` |
| `CCUP` | `COCRDUPC` | Update one card | `CARDDAT`, `CARDAIX` |
| `CT00` | `COTRN00C` | List transactions, a page at a time | `TRANSACT` |
| `CT01` | `COTRN01C` | View one transaction | `TRANSACT` |
| `CT02` | `COTRN02C` | Add a transaction | `TRANSACT`, `ACCTDAT`, `CCXREF`, `CXACAIX` |
| `CB00` | `COBIL00C` | Pay the account balance in full. This writes a payment transaction and updates the balance | `TRANSACT`, `ACCTDAT`, `CXACAIX` |
| `CR00` | `CORPT00C` | Request a transaction report. It writes job lines to the `JOBS` queue, which submits a batch report job | `TRANSACT` |
| `CU00`–`CU03` | `COUSR00C`–`COUSR03C` | List, add, update and delete users (admin) | `USRSEC` |

The `app/csd/CARDDEMO.CSD` file maps each online file name to a dataset:

| Online file | Dataset | Holds |
|---|---|---|
| `ACCTDAT` | `ACCTDATA.VSAM.KSDS` | Accounts |
| `CARDDAT` | `CARDDATA.VSAM.KSDS` | Cards |
| `CARDAIX` | `CARDDATA.VSAM.AIX.PATH` | Cards by account ID |
| `CCXREF` | `CARDXREF.VSAM.KSDS` | Card → customer → account links |
| `CXACAIX` | `CARDXREF.VSAM.AIX.PATH` | The same links, looked up by account ID |
| `CUSTDAT` | `CUSTDATA.VSAM.KSDS` | Customers |
| `TRANSACT` | `TRANSACT.VSAM.KSDS` | Posted transactions |
| `USRSEC` | `USRSEC.VSAM.KSDS` | User IDs, passwords and user types |

## 5. Batch programs and jobs

### Batch programs

| Program | Run by job | What it does |
|---|---|---|
| `CBTRN01C` | (none in `app/jcl`) | Earlier version of daily transaction validation. It reads the daily file and looks up each card and account but does not post |
| `CBTRN02C` | `POSTTRAN` | Posts the daily transactions. Each one is validated: the card must exist, the account must exist, the credit limit must not be exceeded, and the account must not be expired. Failures go to the rejects file with a reason code. Good records are written to the transaction file, and the account balance and category balance are updated |
| `CBACT04C` | `INTCALC` | Calculates monthly interest per account and category, writes interest transactions and adds the interest to the account balance. See [INTCALC_DEEP_DIVE.md](INTCALC_DEEP_DIVE.md) |
| `CBTRN03C` | `TRANREPT` | Prints a transaction detail report for a date range, with totals per page, account and grand total |
| `CBSTM03A` + `CBSTM03B` | `CREASTMT` | Builds account statements in plain text and HTML. `CBSTM03B` is a called file-access subroutine |
| `CBEXPORT` / `CBIMPORT` | `CBEXPORT` / `CBIMPORT` | Packs customers, accounts, cross-references, transactions and cards into one multi-record export file (layout `CVEXPORT`), and splits it back out again |
| `CBACT01C`, `CBACT02C`, `CBACT03C`, `CBCUS01C` | `READACCT`, `READCARD`, `READXREF`, `READCUST` | Read and print a master file. `CBACT01C` also writes copies in other record formats |
| `CSUTLDTC` | called by other programs | Validates dates using the runtime date service `CEEDAYS` |
| `COBSWAIT` | `WAITSTEP` | Waits for a given time |

### Jobs by purpose

| Purpose | Jobs |
|---|---|
| Define and load master files from flat files | `ACCTFILE`, `CARDFILE`, `CUSTFILE`, `XREFFILE`, `DISCGRP`, `TCATBALF`, `TRANCATG`, `TRANTYPE`, `DUSRSECJ`, `TRANFILE`, `DEFCUST` |
| Define generation (GDG) bases | `DEFGDGB`, `DEFGDGD`, `DALYREJS`, `REPTFILE` |
| Close or reopen the online files | `CLOSEFIL`, `OPENFIL` |
| Nightly processing | `POSTTRAN`, `INTCALC`, `TRANBKP`, `COMBTRAN`, `TRANIDX` |
| Outputs | `CREASTMT` (statements), `TRANREPT` (report), `PRTCATBL` (category balance listing), `TXT2PDF1` (statement to PDF) |
| Utilities and samples | `CBEXPORT`, `CBIMPORT`, `READ*`, `ESDSRRDS`, `FTPJCL`, `INTRDRJ1`/`INTRDRJ2`, `WAITSTEP`, `CBADMCDJ` (installs the CICS definitions) |

### The nightly cycle

`scripts/run_full_batch.sh` submits the jobs in this order:

1. `CLOSEFIL` closes the shared files in CICS.
2. Refresh jobs reload the master files from the flat sample files. This is a demo convenience, not a production step.
3. `POSTTRAN` posts the daily transactions.
4. `INTCALC` adds monthly interest and writes interest transactions to a separate file (`SYSTRAN`).
5. `TRANBKP` backs up the transaction file and recreates it empty.
6. `COMBTRAN` sorts the backup and the interest transactions by transaction ID and loads them back into the transaction file.
7. `TRANIDX` rebuilds the alternate index on the transaction file. Its key is the processing timestamp.
8. `OPENFIL` reopens the files in CICS.

`scripts/run_interest_calc.sh` runs only steps 1 and 4–8. `CREASTMT` and `TRANREPT` run after the cycle. `TRANREPT` can also be started from the online report screen (`CR00`).

## 6. Batch jobs and the files they read and write

Arrows into a job are reads. Arrows out of a job are writes. A two-way arrow means the job reads the record and then rewrites it in place.

```mermaid
flowchart LR
    classDef job fill:#dbeafe,stroke:#1e40af,color:#000
    classDef file fill:#fef9c3,stroke:#a16207,color:#000

    LOAD(["Load jobs<br/>ACCTFILE CARDFILE CUSTFILE<br/>XREFFILE DISCGRP TCATBALF<br/>TRANCATG TRANTYPE DUSRSECJ"]):::job
    POSTTRAN(["POSTTRAN<br/>CBTRN02C"]):::job
    INTCALC(["INTCALC<br/>CBACT04C"]):::job
    TRANBKP(["TRANBKP<br/>REPROC + IDCAMS"]):::job
    COMBTRAN(["COMBTRAN<br/>SORT + IDCAMS"]):::job
    TRANIDX(["TRANIDX<br/>IDCAMS"]):::job
    CREASTMT(["CREASTMT<br/>CBSTM03A / CBSTM03B"]):::job
    TRANREPT(["TRANREPT<br/>CBTRN03C"]):::job
    PRTCATBL(["PRTCATBL<br/>REPROC + SORT"]):::job

    PS[("Flat files *.PS<br/>sample data")]:::file
    DALYTRAN[("DALYTRAN.PS<br/>daily transactions")]:::file
    ACCT[("ACCTDATA<br/>accounts")]:::file
    CARD[("CARDDATA<br/>cards")]:::file
    CUST[("CUSTDATA<br/>customers")]:::file
    XREF[("CARDXREF + AIX<br/>card-account links")]:::file
    TCATBAL[("TCATBALF<br/>category balances")]:::file
    DISCGRP[("DISCGRP<br/>interest rates")]:::file
    REF[("TRANTYPE / TRANCATG<br/>code tables")]:::file
    USRSEC[("USRSEC<br/>users")]:::file
    TRANSACT[("TRANSACT + AIX<br/>transaction history")]:::file
    REJS[("DALYREJS(+1)<br/>rejected transactions")]:::file
    SYSTRAN[("SYSTRAN(+1)<br/>interest transactions")]:::file
    BKUP[("TRANSACT.BKUP(+1)<br/>backup")]:::file
    COMB[("TRANSACT.COMBINED(+1)")]:::file
    TRXFL[("TRXFL work files")]:::file
    STMT[("STATEMNT.PS / .HTML<br/>statements")]:::file
    DALY[("TRANSACT.DALY(+1)<br/>filtered copy")]:::file
    DATEPARM[("DATEPARM<br/>report date range")]:::file
    REPT[("TRANREPT(+1)<br/>report")]:::file
    CATREPT[("TCATBALF.REPT<br/>listing")]:::file

    PS --> LOAD
    LOAD --> ACCT & CARD & CUST & XREF & DISCGRP & TCATBAL & REF & USRSEC

    DALYTRAN --> POSTTRAN
    XREF --> POSTTRAN
    POSTTRAN <--> ACCT
    POSTTRAN <--> TCATBAL
    POSTTRAN --> TRANSACT
    POSTTRAN --> REJS

    TCATBAL --> INTCALC
    XREF --> INTCALC
    DISCGRP --> INTCALC
    INTCALC <--> ACCT
    INTCALC --> SYSTRAN

    TRANSACT --> TRANBKP
    TRANBKP --> BKUP
    TRANBKP -.->|delete and redefine empty| TRANSACT

    BKUP --> COMBTRAN
    SYSTRAN --> COMBTRAN
    COMBTRAN --> COMB
    COMB --> COMBTRAN
    COMBTRAN --> TRANSACT

    TRANSACT --> TRANIDX
    TRANIDX -.->|rebuild AIX| TRANSACT

    TRANSACT --> CREASTMT
    XREF --> CREASTMT
    ACCT --> CREASTMT
    CUST --> CREASTMT
    CREASTMT --> TRXFL
    CREASTMT --> STMT

    TRANSACT --> TRANREPT
    XREF --> TRANREPT
    REF --> TRANREPT
    DATEPARM --> TRANREPT
    TRANREPT --> BKUP
    TRANREPT --> DALY
    TRANREPT --> REPT

    TCATBAL --> PRTCATBL
    PRTCATBL --> CATREPT
```

## 7. Copybooks

Copybooks are the contract between programs and files. When two programs `COPY` the same layout, they agree byte for byte on the record. To change a record, change the copybook and recompile every program that uses it.

**Data record layouts**

| Copybook | Record | Length | Key | Used by |
|---|---|---|---|---|
| `CVACT01Y` | Account: status, current balance, credit limits, open/expiry/reissue dates, current-cycle credit and debit, ZIP, account group ID | 300 | `ACCT-ID` (11 digits) | Account view/update, bill pay, add transaction, posting, interest, statements |
| `CVACT02Y` | Card: number, account ID, CVV, embossed name, expiry date, status | 150 | `CARD-NUM` (16) | Card list/view/update, export |
| `CVACT03Y` | Card cross-reference: card number → customer ID → account ID | 50 | `XREF-CARD-NUM`; AIX on `XREF-ACCT-ID` | Most programs that move between card and account |
| `CVCUS01Y` / `CUSTREC` | Customer: name, address, phones, SSN, government ID, date of birth, FICO score | 500 | `CUST-ID` (9) | Account view/update, statements, export |
| `CVTRA01Y` | Transaction category balance: account + type + category → balance | 50 | account + type + category | Posting, interest |
| `CVTRA02Y` | Disclosure group: account group + type + category → interest rate | 50 | group + type + category | Interest |
| `CVTRA03Y` | Transaction type code → description | 60 | type | Report |
| `CVTRA04Y` | Transaction type + category → description | 60 | type + category | Report |
| `CVTRA05Y` | Transaction (posted history) | 350 | `TRAN-ID` (16); AIX on processing timestamp | Online transaction screens, posting, interest, report, statements |
| `CVTRA06Y` | Daily transaction (input to posting). It has the same shape as `CVTRA05Y` | 350 | `DALYTRAN-ID` | `CBTRN01C`, `CBTRN02C` |
| `CVTRA07Y` | Report headings and detail lines | — | — | `CBTRN03C` |
| `CSUSR01Y` | User security: user ID, name, password, type (`A` admin / `U` user) | 80 | `SEC-USR-ID` (8) | Sign-on, menus, user admin |
| `COSTM01` | Transaction layout re-keyed by card for statements | 350 | card + transaction ID | `CBSTM03A` |
| `CVEXPORT` | Multi-record export layout | 500 | — | `CBEXPORT`, `CBIMPORT` |

**Shared code and online support**

| Copybook | Purpose |
|---|---|
| `COCOM01Y` | COMMAREA passed between online programs: who the user is, where they came from, and the selected account and card |
| `COMEN02Y`, `COADM02Y` | Menu option tables: option number, label, program to start, and user type allowed |
| `COTTL01Y`, `CSDAT01Y`, `CSMSG01Y`, `CSMSG02Y` | Screen titles, current date and time, common messages |
| `CSSETATY`, `CSSTRPFY` | Code fragments that set screen field attributes and store the key the user pressed |
| `CSLKPCDY` | Lookup tables (phone area codes, US state codes, valid state/ZIP prefixes) used for validation |
| `CSUTLDWY`, `CSUTLDPY` | Date validation working storage and procedure code |
| `CODATECN` | Date format conversion fields used by `CBACT01C` |
| `CVCRD01Y` | Working fields shared by the card and account screens |
| `UNUSED1Y` | Not referenced |

## 8. Data files

| Dataset (HLQ omitted) | Type | Copybook | Sample records | Written by | Read by |
|---|---|---|---|---|---|
| `ACCTDATA.VSAM.KSDS` | KSDS | `CVACT01Y` | 50 | `ACCTFILE` load, `POSTTRAN`, `INTCALC`, account update, bill pay | Online account screens, `CREASTMT`, `CBEXPORT` |
| `CARDDATA.VSAM.KSDS` + AIX | KSDS | `CVACT02Y` | 50 | `CARDFILE` load, card update | Card screens, account screens, `CBEXPORT` |
| `CUSTDATA.VSAM.KSDS` | KSDS | `CVCUS01Y` | 50 | `CUSTFILE` load, account update | Account screens, `CREASTMT`, `CBEXPORT` |
| `CARDXREF.VSAM.KSDS` + AIX | KSDS | `CVACT03Y` | 50 | `XREFFILE` load | `POSTTRAN`, `INTCALC`, `CREASTMT`, `TRANREPT`, online screens |
| `TRANSACT.VSAM.KSDS` + AIX | KSDS | `CVTRA05Y` | loaded by `TRANFILE` from `DALYTRAN.PS.INIT` | `POSTTRAN`, `COMBTRAN`, add transaction, bill pay | Online transaction screens, `TRANREPT`, `CREASTMT`, `TRANBKP` |
| `DALYTRAN.PS` | Sequential | `CVTRA06Y` | 300 | Supplied from outside | `POSTTRAN` |
| `DALYREJS(+1)` | Sequential, new generation each run | `CVTRA06Y` + 80-byte reason | — | `POSTTRAN` | People |
| `TCATBALF.VSAM.KSDS` | KSDS | `CVTRA01Y` | 50 | `TCATBALF` load, `POSTTRAN` | `INTCALC`, `PRTCATBL` |
| `DISCGRP.VSAM.KSDS` | KSDS | `CVTRA02Y` | 51 (17 each for groups `A000000000`, `DEFAULT`, `ZEROAPR`) | `DISCGRP` load | `INTCALC` |
| `SYSTRAN(+1)` | Sequential, new generation each run | `CVTRA05Y` | — | `INTCALC` | `COMBTRAN` |
| `TRANTYPE.VSAM.KSDS` | KSDS | `CVTRA03Y` | 7 | `TRANTYPE` load | `TRANREPT` |
| `TRANCATG.VSAM.KSDS` | KSDS | `CVTRA04Y` | 18 | `TRANCATG` load | `TRANREPT` |
| `USRSEC.VSAM.KSDS` | KSDS | `CSUSR01Y` | sample users | `DUSRSECJ` load, user admin screens | Sign-on and menus |

Readable copies of the sample data are in `app/data/ASCII`. Amounts there use mainframe "zoned decimal" signs: the last digit of a signed number is a letter or symbol (`{` means +0, `}` means −0).

## 9. How it all connects

```text
Terminal user ──► CICS transaction (CC00, CM00, ...) ──► COBOL program ──► BMS screen
                                   │                            │
                                   │                            └─► online file name (ACCTDAT, ...) ──► VSAM dataset
                                   └─ CR00 report request ──► JOBS queue ──► batch report job
Scheduler / scripts ──► JCL job ──► COBOL program or utility ──► DD name ──► VSAM or sequential dataset
                         (record layouts for both sides come from the same copybooks)
```

- **Online and batch share data.** Both sides read the same VSAM datasets. The online side uses CICS file names and the batch side uses JCL DD names. Batch closes the online files before it updates them.
- **Copybooks hold the schema.** There is no database catalogue in the base application. The record layout exists only in the copybooks, so they are the first thing to convert.
- **Keys join the data.** A card number finds the cross-reference record, which gives the customer ID and account ID. The account's group ID plus a transaction type and category finds an interest rate.
- **Generations give history.** Each run of `POSTTRAN`, `INTCALC`, `TRANBKP` and `TRANREPT` creates a new generation, so earlier runs' outputs are kept.

## 10. Optional modules

These are separate, self-contained extensions. Each has its own README and its own programs, copybooks, screens, JCL and CICS definitions.

| Module | Adds |
|---|---|
| `app/app-authorization-ims-db2-mq` | Card authorisation requests arrive on an MQ queue. Pending authorisations are stored in IMS DB and fraud cases in DB2. Includes online screens to view authorisations and mark them as fraud, and a batch program (`CBPAUP0C`) that deletes expired pending authorisations |
| `app/app-transaction-type-db2` | Transaction types and categories kept in DB2 tables, with online maintenance screens and a batch job that applies changes |
| `app/app-vsam-mq` | Account and system-date enquiries received over MQ, answered from the VSAM account file |
