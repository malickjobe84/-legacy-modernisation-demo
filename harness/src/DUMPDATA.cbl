      ******************************************************************
      * Harness unloader: turns the CBACT04C outputs into text.
      *  TRANSACT (sequential, LRECL 350) -> TRANRAW (one record/line)
      *                                   -> TRANDEC (decoded fields)
      *  ACCTFILE (indexed,   LRECL 300)  -> ACCTRAW (one record/line)
      *                                   -> ACCTDEC (decoded fields)
      * TRAN-ORIG-TS / TRAN-PROC-TS hold the wall-clock time of the run.
      * They are checked for the DB2 timestamp layout and then masked.
      ******************************************************************
       IDENTIFICATION DIVISION.
       PROGRAM-ID. DUMPDATA.
       ENVIRONMENT DIVISION.
       INPUT-OUTPUT SECTION.
       FILE-CONTROL.
           SELECT TRANSACT-FILE ASSIGN TO TRANSACT
                  ORGANIZATION IS SEQUENTIAL
                  FILE STATUS IS WS-IN-STATUS.
           SELECT ACCOUNT-FILE ASSIGN TO ACCTFILE
                  ORGANIZATION IS INDEXED
                  ACCESS MODE  IS SEQUENTIAL
                  RECORD KEY   IS FD-ACCT-ID
                  FILE STATUS  IS WS-IN-STATUS.
           SELECT TRAN-RAW ASSIGN TO TRANRAW
                  ORGANIZATION IS LINE SEQUENTIAL.
           SELECT TRAN-DEC ASSIGN TO TRANDEC
                  ORGANIZATION IS LINE SEQUENTIAL.
           SELECT ACCT-RAW ASSIGN TO ACCTRAW
                  ORGANIZATION IS LINE SEQUENTIAL.
           SELECT ACCT-DEC ASSIGN TO ACCTDEC
                  ORGANIZATION IS LINE SEQUENTIAL.
       DATA DIVISION.
       FILE SECTION.
       FD  TRANSACT-FILE.
       01  FD-TRANFILE-REC             PIC X(350).
       FD  ACCOUNT-FILE.
       01  FD-ACCTFILE-REC.
           05 FD-ACCT-ID               PIC X(11).
           05 FILLER                   PIC X(289).
       FD  TRAN-RAW.
       01  TRAN-RAW-REC                PIC X(350).
       FD  TRAN-DEC.
       01  TRAN-DEC-REC                PIC X(600).
       FD  ACCT-RAW.
       01  ACCT-RAW-REC                PIC X(300).
       FD  ACCT-DEC.
       01  ACCT-DEC-REC                PIC X(400).
       WORKING-STORAGE SECTION.
       COPY CVTRA05Y.
       COPY CVACT01Y.
       01  WS-IN-STATUS                PIC XX.
       01  WS-EOF                      PIC X.
       01  WS-TRAN-COUNT               PIC 9(7) VALUE 0.
       01  WS-ACCT-COUNT               PIC 9(7) VALUE 0.
       01  WS-TS                       PIC X(26).
       01  WS-TS-OK                    PIC X.
       01  WS-TS-MASK                  PIC X(26)
                                VALUE 'YYYY-MM-DD-HH.MI.SS.NN0000'.
       01  WS-AMT9                     PIC -(9)9.99.
       01  WS-AMT10A                   PIC -(10)9.99.
       01  WS-AMT10B                   PIC -(10)9.99.
       01  WS-AMT10C                   PIC -(10)9.99.
       01  WS-AMT10D                   PIC -(10)9.99.
       01  WS-AMT10E                   PIC -(10)9.99.
       PROCEDURE DIVISION.
           OPEN INPUT TRANSACT-FILE
           IF WS-IN-STATUS NOT = '00'
               DISPLAY 'DUMPDATA: OPEN TRANSACT FAILED ' WS-IN-STATUS
               MOVE 16 TO RETURN-CODE
               STOP RUN
           END-IF
           OPEN OUTPUT TRAN-RAW TRAN-DEC
           MOVE 'N' TO WS-EOF
           PERFORM UNTIL WS-EOF = 'Y'
               READ TRANSACT-FILE INTO TRAN-RECORD
                 AT END MOVE 'Y' TO WS-EOF
                 NOT AT END PERFORM DUMP-TRAN
               END-READ
           END-PERFORM
           CLOSE TRANSACT-FILE TRAN-RAW TRAN-DEC

           OPEN INPUT ACCOUNT-FILE
           IF WS-IN-STATUS NOT = '00'
               DISPLAY 'DUMPDATA: OPEN ACCTFILE FAILED ' WS-IN-STATUS
               MOVE 16 TO RETURN-CODE
               STOP RUN
           END-IF
           OPEN OUTPUT ACCT-RAW ACCT-DEC
           MOVE 'N' TO WS-EOF
           PERFORM UNTIL WS-EOF = 'Y'
               READ ACCOUNT-FILE INTO ACCOUNT-RECORD
                 AT END MOVE 'Y' TO WS-EOF
                 NOT AT END PERFORM DUMP-ACCT
               END-READ
           END-PERFORM
           CLOSE ACCOUNT-FILE ACCT-RAW ACCT-DEC
           DISPLAY 'DUMPDATA: TRANSACTIONS ' WS-TRAN-COUNT
                   ' ACCOUNTS ' WS-ACCT-COUNT
           GOBACK.

       DUMP-TRAN.
           ADD 1 TO WS-TRAN-COUNT
           MOVE TRAN-ORIG-TS TO WS-TS
           PERFORM MASK-TS
           MOVE WS-TS TO TRAN-ORIG-TS
           MOVE TRAN-PROC-TS TO WS-TS
           PERFORM MASK-TS
           MOVE WS-TS TO TRAN-PROC-TS
           MOVE TRAN-RECORD TO TRAN-RAW-REC
           WRITE TRAN-RAW-REC
           MOVE TRAN-AMT TO WS-AMT9
           MOVE SPACES TO TRAN-DEC-REC
           STRING 'TRAN-ID=' TRAN-ID
                  ' TYPE=' TRAN-TYPE-CD
                  ' CAT=' TRAN-CAT-CD
                  ' SOURCE=[' TRAN-SOURCE ']'
                  ' AMT=' WS-AMT9
                  ' CARD=' TRAN-CARD-NUM
                  ' MERCH-ID=' TRAN-MERCHANT-ID
                  ' MERCH-NAME=[' TRAN-MERCHANT-NAME ']'
                  ' MERCH-CITY=[' TRAN-MERCHANT-CITY ']'
                  ' MERCH-ZIP=[' TRAN-MERCHANT-ZIP ']'
                  ' ORIG-TS=' TRAN-ORIG-TS
                  ' PROC-TS=' TRAN-PROC-TS
                  ' DESC=[' TRAN-DESC ']'
                  DELIMITED BY SIZE INTO TRAN-DEC-REC
           END-STRING
           WRITE TRAN-DEC-REC.

       MASK-TS.
           MOVE 'Y' TO WS-TS-OK
           IF WS-TS(1:4)  NOT NUMERIC OR WS-TS(5:1)  NOT = '-'
           OR WS-TS(6:2)  NOT NUMERIC OR WS-TS(8:1)  NOT = '-'
           OR WS-TS(9:2)  NOT NUMERIC OR WS-TS(11:1) NOT = '-'
           OR WS-TS(12:2) NOT NUMERIC OR WS-TS(14:1) NOT = '.'
           OR WS-TS(15:2) NOT NUMERIC OR WS-TS(17:1) NOT = '.'
           OR WS-TS(18:2) NOT NUMERIC OR WS-TS(20:1) NOT = '.'
           OR WS-TS(21:2) NOT NUMERIC OR WS-TS(23:4) NOT = '0000'
               MOVE 'N' TO WS-TS-OK
           END-IF
           IF WS-TS-OK = 'Y'
               MOVE WS-TS-MASK TO WS-TS
           ELSE
               DISPLAY 'DUMPDATA: UNEXPECTED TIMESTAMP [' WS-TS
                       '] LEFT UNMASKED'
           END-IF.

       DUMP-ACCT.
           ADD 1 TO WS-ACCT-COUNT
           MOVE ACCOUNT-RECORD TO ACCT-RAW-REC
           WRITE ACCT-RAW-REC
           MOVE ACCT-CURR-BAL          TO WS-AMT10A
           MOVE ACCT-CREDIT-LIMIT      TO WS-AMT10B
           MOVE ACCT-CASH-CREDIT-LIMIT TO WS-AMT10C
           MOVE ACCT-CURR-CYC-CREDIT   TO WS-AMT10D
           MOVE ACCT-CURR-CYC-DEBIT    TO WS-AMT10E
           MOVE SPACES TO ACCT-DEC-REC
           STRING 'ACCT-ID=' ACCT-ID
                  ' STATUS=' ACCT-ACTIVE-STATUS
                  ' CURR-BAL=' WS-AMT10A
                  ' CREDIT-LIMIT=' WS-AMT10B
                  ' CASH-LIMIT=' WS-AMT10C
                  ' CYC-CREDIT=' WS-AMT10D
                  ' CYC-DEBIT=' WS-AMT10E
                  ' OPEN=' ACCT-OPEN-DATE
                  ' EXPIRY=' ACCT-EXPIRAION-DATE
                  ' REISSUE=' ACCT-REISSUE-DATE
                  ' ZIP=[' ACCT-ADDR-ZIP ']'
                  ' GROUP-ID=[' ACCT-GROUP-ID ']'
                  DELIMITED BY SIZE INTO ACCT-DEC-REC
           END-STRING
           WRITE ACCT-DEC-REC.
