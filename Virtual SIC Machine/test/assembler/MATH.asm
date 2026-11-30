MATH     START  0
         EXTDEF SOMA, DADO_EXT
DADO_EXT WORD   1                 ; 000000
PTR_LOC  WORD   DADO_EXT          ; 000001
SOMA     ADD    DADO_EXT          ; 000002 (PC=3, disp=-3 -> FFD)
         RSUB                     ; 000003
         END
