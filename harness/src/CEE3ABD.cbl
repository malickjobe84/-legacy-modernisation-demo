      ******************************************************************
      * Harness stub for the LE service CEE3ABD (abend with code).
      * Prints the abend code and ends the run unit with
      * RETURN-CODE = abend code (shell sees code MOD 256).
      ******************************************************************
       IDENTIFICATION DIVISION.
       PROGRAM-ID. CEE3ABD.
       DATA DIVISION.
       WORKING-STORAGE SECTION.
       01  WS-CODE                 PIC 9(9).
       LINKAGE SECTION.
       01  ABCODE                  PIC S9(9) BINARY.
       01  TIMING                  PIC S9(9) BINARY.
       PROCEDURE DIVISION USING ABCODE TIMING.
           MOVE ABCODE TO WS-CODE
           DISPLAY 'CEE3ABD: USER ABEND U' WS-CODE(6:4)
                   ' TIMING=' TIMING
           MOVE ABCODE TO RETURN-CODE
           STOP RUN.
