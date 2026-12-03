      ******************************************************************
      * Harness driver: emulates z/OS EXEC PGM=CBACT04C,PARM='...'.
      * Builds the halfword-length PARM block and CALLs CBACT04C.
      * Usage: RUNINTC <parm>   e.g. RUNINTC 2022071800
      ******************************************************************
       IDENTIFICATION DIVISION.
       PROGRAM-ID. RUNINTC.
       DATA DIVISION.
       WORKING-STORAGE SECTION.
       01  WS-ARG                  PIC X(100) VALUE SPACES.
       01  EXTERNAL-PARMS.
           05  PARM-LENGTH         PIC S9(04) COMP.
           05  PARM-DATA           PIC X(100).
       PROCEDURE DIVISION.
           ACCEPT WS-ARG FROM COMMAND-LINE
           MOVE WS-ARG TO PARM-DATA
           IF WS-ARG = SPACES
               MOVE 0 TO PARM-LENGTH
           ELSE
               MOVE FUNCTION LENGTH(FUNCTION TRIM(WS-ARG TRAILING))
                 TO PARM-LENGTH
           END-IF
           CALL 'CBACT04C' USING EXTERNAL-PARMS
           GOBACK.
