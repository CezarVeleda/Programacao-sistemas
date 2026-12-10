package assembler;

/**
 * Dependency-free tests for Montador (the project has no JUnit on the classpath).
 * Run with: java -cp build/classes assembler.MontadorTest
 */
public class MontadorTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        run("flat output includes WORD, BYTE and RESW words", MontadorTest::flatOutputHasData);
        run("SHIFTL r,n encodes n-1", MontadorTest::shiftl);
        run("SHIFTR r,16 encodes 15", MontadorTest::shiftr);
        run("shift count out of 1..16 is rejected", MontadorTest::shiftRange);
        run("EQU number is an absolute immediate", MontadorTest::equAbsolute);
        run("EQU * is a relative symbol", MontadorTest::equStar);
        run("EQU with an undefined symbol is rejected", MontadorTest::equForwardReference);
        run("ORG / CSECT / LTORG / USE are rejected", MontadorTest::unsupportedDirectives);
        run("F3 immediate accepts 0..4095", MontadorTest::immediateBounds);
        run("F3 immediate rejects negative and > 4095", MontadorTest::immediateOutOfRange);
        run("F4 immediate accepts negative values", MontadorTest::format4NegativeImmediate);
        run("BASE LABEL turns on base-relative addressing", MontadorTest::baseLabel);
        run("BASE with an unknown label is rejected", MontadorTest::baseUnknown);
        run("MAIN.asm/MATH.asm from the spec", MontadorTest::specExample);
        run("mont-test.txt runs in the VM and leaves A = 99", MontadorTest::montTestRuns);
        run("mont-test.txt matches mont-test-result.txt", MontadorTest::montTestMatchesExpected);

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ---- tests ----

    static void flatOutputHasData() {
        Montador m = assemble(
                "P        START  0",
                "INICIO   LDA    VAL",
                "         RSUB",
                "VAL      WORD   10",
                "BUF      RESW   2",
                "TXT      BYTE   C'AB'",
                "         END    INICIO");
        String[] w = m.getCodigoObjeto().trim().split("\\R");
        check(w.length == 6, "6 words expected, got " + w.length + ": " + m.getCodigoObjeto());
        check(w[2].equals("00000A"), "WORD value: " + w[2]);
        check(w[3].equals("000000") && w[4].equals("000000"), "RESW zero words");
        check(w[5].equals("414200"), "BYTE value: " + w[5]);
    }

    static void shiftl() {
        check(firstWord("         SHIFTL A,4").equals("A40300"), firstWord("         SHIFTL A,4"));
    }

    static void shiftr() {
        check(firstWord("         SHIFTR S,16").equals("A84F00"), firstWord("         SHIFTR S,16"));
    }

    static void shiftRange() {
        expectError("deslocamento", "         SHIFTL A,0");
        expectError("deslocamento", "         SHIFTL A,17");
        expectError("deslocamento", "         SHIFTL A,B");
    }

    static void equAbsolute() {
        Montador m = assemble(
                "P        START  0",
                "TAM      EQU    5",
                "         LDA    #TAM",
                "         END");
        check(m.getCodigoObjeto().trim().equals("010005"), m.getCodigoObjeto());
    }

    static void equStar() {
        Montador m = assemble(
                "P        START  0",
                "         LDA    #1",
                "AQUI     EQU    *",
                "         J      AQUI",
                "         END");
        // J AQUI: AQUI = 1, J at word 1, PC = 2 -> disp -1 (FFF), p = 1
        check(m.getCodigoObjeto().trim().split("\\R")[1].equals("3F2FFF"), m.getCodigoObjeto());
    }

    static void equForwardReference() {
        expectError("EQU", "A        EQU    LATER", "LATER    WORD   1");
    }

    static void unsupportedDirectives() {
        for (String d : new String[]{"ORG    10", "CSECT", "LTORG", "USE    X"}) {
            expectError("não suportada", "         " + d);
        }
    }

    static void immediateBounds() {
        check(firstWord("         LDA    #4095").equals("010FFF"), firstWord("         LDA    #4095"));
        check(firstWord("         LDA    #0").equals("010000"), firstWord("         LDA    #0"));
    }

    static void immediateOutOfRange() {
        expectError("Imediato", "         LDA    #4096");
        expectError("Imediato", "         LDA    #-1");
    }

    static void format4NegativeImmediate() {
        check(firstWord("         +LDA   #-1").equals("011FFF"), firstWord("         +LDA   #-1"));
    }

    static void baseLabel() {
        // TAB is > 2047 words away: PC-relative is out of range, base-relative (b=1) must be used
        Montador m = assemble(
                "P        START  0",
                "         LDB    #TAB",
                "         BASE   TAB",
                "         LDA    TAB",
                "         RSUB",
                "         RESW   3000",
                "TAB      WORD   7",
                "         END");
        String second = m.getCodigoObjeto().trim().split("\\R")[1];
        check(second.equals("034000"), "base-relative LDA expected, got " + second);
    }

    static void baseUnknown() {
        expectError("BASE", "         BASE   NOPE");
    }

    static void specExample() {
        Montador main = assemble(
                "MAIN     START  0",
                "         EXTREF SOMA, DADO_EXT",
                "VALOR1   WORD   5",
                "PTR_V1   WORD   VALOR1",
                "REF_EXT  WORD   DADO_EXT+2",
                "RES      RESW   1",
                "RETADR   RESW   1",
                "INICIO   STL    RETADR",
                "         LDA    VALOR1",
                "         +JSUB  SOMA",
                "         STA    RES",
                "         LDL    RETADR",
                "         RSUB",
                "         END    INICIO");
        String obj = main.getArquivoObjeto();
        check(obj.startsWith("H MAIN 000000 00000C"), obj);
        check(obj.contains("U SOMA 000007 A20 +"), obj);
        check(obj.contains("E 000005"), obj);
    }

    static void montTestRuns() throws Exception {
        Montador m = new Montador();
        m.montar(java.nio.file.Files.readString(MONT_TEST));
        virtualmachine.MaquinaSic vm = new virtualmachine.MaquinaSic();
        vm.compilar(m.getCodigoObjeto(), true);
        vm.run();
        virtualmachine.Snapshot s = vm.getMachineStateSnapshot();
        check(s.executionEnded && s.PC == -1, "should end through RSUB, PC=" + s.PC);
        check(s.A == 99, "A = " + s.A);
    }

    static void montTestMatchesExpected() throws Exception {
        Montador m = new Montador();
        m.montar(java.nio.file.Files.readString(MONT_TEST));
        String expected = java.nio.file.Files.readString(MONT_TEST_RESULT);
        check(m.getCodigoObjeto().strip().equals(expected.strip()), "flat output differs from mont-test-result.txt");
    }

    // ---- helpers ----

    /** Paths are relative to the "Virtual SIC Machine/" folder, like in LinkerPass1Test. */
    private static final java.nio.file.Path MONT_TEST =
            java.nio.file.Paths.get("src/assembler/test-material/mont-test.txt");
    private static final java.nio.file.Path MONT_TEST_RESULT =
            java.nio.file.Paths.get("src/assembler/test-material/mont-test-result.txt");

    private static Montador assemble(String... lines) {
        Montador m = new Montador();
        m.montar(String.join("\n", lines));
        return m;
    }

    /** First machine word of a one-instruction program. */
    private static String firstWord(String instruction) {
        Montador m = assemble("P        START  0", instruction, "         END");
        return m.getCodigoObjeto().trim().split("\\R")[0].split(" ")[0];
    }

    private static void expectError(String messagePart, String... bodyLines) {
        String[] lines = new String[bodyLines.length + 2];
        lines[0] = "P        START  0";
        System.arraycopy(bodyLines, 0, lines, 1, bodyLines.length);
        lines[lines.length - 1] = "         END";
        try {
            assemble(lines);
        } catch (RuntimeException e) {
            check(e.getMessage() != null && e.getMessage().contains(messagePart),
                    "message should contain '" + messagePart + "' but was: " + e.getMessage());
            return;
        }
        throw new AssertionError("expected an assembly error containing '" + messagePart + "'");
    }

    @FunctionalInterface
    private interface Body {
        void run() throws Exception;
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("PASS  " + name);
        } catch (Throwable e) {
            failed++;
            System.out.println("FAIL  " + name + " -> " + e);
        }
    }

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }
}
