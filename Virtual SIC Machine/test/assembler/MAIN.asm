MAIN     START  0
         EXTREF SOMA, DADO_EXT
VALOR1   WORD   5                 ; 000000
PTR_V1   WORD   VALOR1            ; 000001
REF_EXT  WORD   DADO_EXT+2        ; 000002
RES      RESW   1                 ; 000003
RETADR   RESW   1                 ; 000004
INICIO   STL    RETADR            ; 000005 (PC=6, disp=-2 -> FFE)
         LDA    VALOR1            ; 000006 (PC=7, disp=-7 -> FF9)
         +JSUB  SOMA              ; 000007 e 000008 (F4 externo)
         STA    RES               ; 000009 (PC=10, disp=-7 -> FF9)
         LDL    RETADR            ; 00000A (PC=11, disp=-7 -> FF9)
         RSUB                     ; 00000B
         END    INICIO
