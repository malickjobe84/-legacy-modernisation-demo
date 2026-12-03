      ******************************************************************
      * Harness loader: builds the four indexed (VSAM KSDS equivalent)
      * input files of CBACT04C from line-sequential ASCII text.
      * Key definitions mirror the SELECTs in app/cbl/CBACT04C.cbl.
      ******************************************************************
       IDENTIFICATION DIVISION.
       PROGRAM-ID. LOADDATA.
       ENVIRONMENT DIVISION.
       INPUT-OUTPUT SECTION.
       FILE-CONTROL.
           SELECT TCAT-IN  ASSIGN TO TCATIN
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-IN-STATUS.
           SELECT XREF-IN  ASSIGN TO XREFIN
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-IN-STATUS.
           SELECT DISC-IN  ASSIGN TO DISCIN
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-IN-STATUS.
           SELECT ACCT-IN  ASSIGN TO ACCTIN
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-IN-STATUS.
           SELECT TCATBAL-FILE ASSIGN TO TCATBALF
                  ORGANIZATION IS INDEXED
                  ACCESS MODE  IS DYNAMIC
                  RECORD KEY   IS FD-TRAN-CAT-KEY
                  FILE STATUS  IS WS-OUT-STATUS.
           SELECT XREF-FILE ASSIGN TO XREFFILE
                  ORGANIZATION IS INDEXED
                  ACCESS MODE  IS DYNAMIC
                  RECORD KEY   IS FD-XREF-CARD-NUM
                  ALTERNATE RECORD KEY IS FD-XREF-ACCT-ID
                  FILE STATUS  IS WS-OUT-STATUS.
           SELECT DISCGRP-FILE ASSIGN TO DISCGRP
                  ORGANIZATION IS INDEXED
                  ACCESS MODE  IS DYNAMIC
                  RECORD KEY   IS FD-DISCGRP-KEY
                  FILE STATUS  IS WS-OUT-STATUS.
           SELECT ACCOUNT-FILE ASSIGN TO ACCTFILE
                  ORGANIZATION IS INDEXED
                  ACCESS MODE  IS DYNAMIC
                  RECORD KEY   IS FD-ACCT-ID
                  FILE STATUS  IS WS-OUT-STATUS.
       DATA DIVISION.
       FILE SECTION.
       FD  TCAT-IN.
       01  TCAT-IN-REC                 PIC X(50).
       FD  XREF-IN.
       01  XREF-IN-REC                 PIC X(50).
       FD  DISC-IN.
       01  DISC-IN-REC                 PIC X(50).
       FD  ACCT-IN.
       01  ACCT-IN-REC                 PIC X(300).
       FD  TCATBAL-FILE.
       01  FD-TRAN-CAT-BAL-RECORD.
           05 FD-TRAN-CAT-KEY          PIC X(17).
           05 FILLER                   PIC X(33).
       FD  XREF-FILE.
       01  FD-XREFFILE-REC.
           05 FD-XREF-CARD-NUM         PIC X(16).
           05 FILLER                   PIC X(09).
           05 FD-XREF-ACCT-ID          PIC X(11).
           05 FILLER                   PIC X(14).
       FD  DISCGRP-FILE.
       01  FD-DISCGRP-REC.
           05 FD-DISCGRP-KEY           PIC X(16).
           05 FILLER                   PIC X(34).
       FD  ACCOUNT-FILE.
       01  FD-ACCTFILE-REC.
           05 FD-ACCT-ID               PIC X(11).
           05 FILLER                   PIC X(289).
       WORKING-STORAGE SECTION.
       01  WS-IN-STATUS                PIC XX.
       01  WS-OUT-STATUS               PIC XX.
       01  WS-EOF                      PIC X.
       01  WS-COUNT                    PIC 9(7).
       01  WS-NAME                     PIC X(8).
       PROCEDURE DIVISION.
           MOVE 'TCATBALF' TO WS-NAME
           OPEN INPUT TCAT-IN OUTPUT TCATBAL-FILE
           PERFORM CHECK-OPEN
           MOVE 'N' TO WS-EOF MOVE 0 TO WS-COUNT
           PERFORM UNTIL WS-EOF = 'Y'
               READ TCAT-IN AT END MOVE 'Y' TO WS-EOF
               NOT AT END
                   WRITE FD-TRAN-CAT-BAL-RECORD FROM TCAT-IN-REC
                   PERFORM CHECK-WRITE
               END-READ
           END-PERFORM
           CLOSE TCAT-IN TCATBAL-FILE
           PERFORM SHOW-COUNT

           MOVE 'XREFFILE' TO WS-NAME
           OPEN INPUT XREF-IN OUTPUT XREF-FILE
           PERFORM CHECK-OPEN
           MOVE 'N' TO WS-EOF MOVE 0 TO WS-COUNT
           PERFORM UNTIL WS-EOF = 'Y'
               READ XREF-IN AT END MOVE 'Y' TO WS-EOF
               NOT AT END
                   WRITE FD-XREFFILE-REC FROM XREF-IN-REC
                   PERFORM CHECK-WRITE
               END-READ
           END-PERFORM
           CLOSE XREF-IN XREF-FILE
           PERFORM SHOW-COUNT

           MOVE 'DISCGRP' TO WS-NAME
           OPEN INPUT DISC-IN OUTPUT DISCGRP-FILE
           PERFORM CHECK-OPEN
           MOVE 'N' TO WS-EOF MOVE 0 TO WS-COUNT
           PERFORM UNTIL WS-EOF = 'Y'
               READ DISC-IN AT END MOVE 'Y' TO WS-EOF
               NOT AT END
                   WRITE FD-DISCGRP-REC FROM DISC-IN-REC
                   PERFORM CHECK-WRITE
               END-READ
           END-PERFORM
           CLOSE DISC-IN DISCGRP-FILE
           PERFORM SHOW-COUNT

           MOVE 'ACCTFILE' TO WS-NAME
           OPEN INPUT ACCT-IN OUTPUT ACCOUNT-FILE
           PERFORM CHECK-OPEN
           MOVE 'N' TO WS-EOF MOVE 0 TO WS-COUNT
           PERFORM UNTIL WS-EOF = 'Y'
               READ ACCT-IN AT END MOVE 'Y' TO WS-EOF
               NOT AT END
                   WRITE FD-ACCTFILE-REC FROM ACCT-IN-REC
                   PERFORM CHECK-WRITE
               END-READ
           END-PERFORM
           CLOSE ACCT-IN ACCOUNT-FILE
           PERFORM SHOW-COUNT
           GOBACK.

       CHECK-OPEN.
           IF WS-IN-STATUS NOT = '00' OR WS-OUT-STATUS NOT = '00'
               DISPLAY 'LOADDATA: OPEN FAILED FOR ' WS-NAME
                       ' IN=' WS-IN-STATUS ' OUT=' WS-OUT-STATUS
               MOVE 16 TO RETURN-CODE
               STOP RUN
           END-IF.
       CHECK-WRITE.
           IF WS-OUT-STATUS NOT = '00'
               DISPLAY 'LOADDATA: WRITE FAILED FOR ' WS-NAME
                       ' STATUS=' WS-OUT-STATUS ' RECORD ' WS-COUNT
               MOVE 16 TO RETURN-CODE
               STOP RUN
           END-IF
           ADD 1 TO WS-COUNT.
       SHOW-COUNT.
           DISPLAY 'LOADDATA: ' WS-NAME ' LOADED ' WS-COUNT ' RECORDS'.
