package virtualmachine;

import java.lang.reflect.Field;

/**
 * Dependency-free tests for the MaquinaSic execution cycle (the project has no JUnit on the
 * classpath). Group 4 (format 2) has its own suite in TestesGrupo4.
 * Run with: java -cp build/classes virtualmachine.MaquinaSicTest
 */
public class MaquinaSicTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        run("F3 immediate is unsigned (LDA #3000)", MaquinaSicTest::immediateUnsigned);
        run("F3 immediate keeps addresses >= 2048 (LDB #2500)", MaquinaSicTest::immediateAddress);
        run("F4 immediate is signed (+LDA #-1)", MaquinaSicTest::format4NegativeImmediate);
        run("PC-relative displacement is signed", MaquinaSicTest::pcRelativeBackwards);
        run("address outside memory stops the run, no exception", MaquinaSicTest::outOfBoundsStops);
        run("unknown opcode stops the run", MaquinaSicTest::unknownOpcode);
        run("endless loop is cut by the step limit", MaquinaSicTest::endlessLoopCut);
        run("TIX compares the truncated 24-bit X", MaquinaSicTest::tixOverflow);
        run("SHIFTL is a 24-bit rotation", MaquinaSicTest::shiftlRotates);
        run("RSUB with L=-1 ends the program", MaquinaSicTest::rsubEnds);

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ---- tests ----

    static void immediateUnsigned() {
        Snapshot s = runWords("010BB8 4F0000");
        check(s.A == 3000, "A = " + s.A);
    }

    static void immediateAddress() {
        Snapshot s = runWords("6909C4 4F0000");
        check(s.B == 0x9C4, "B = " + s.B);
    }

    static void format4NegativeImmediate() {
        Snapshot s = runWords("011FFF FF0000 4F0000");
        check(s.A == -1, "A = " + s.A);
    }

    static void pcRelativeBackwards() {
        MaquinaSic m = new MaquinaSic();
        m.compilar("000005 032FFE 4F0000", true); // word 1: LDA with disp -2 -> word 0
        m.setPC(1);
        m.run();
        check(m.getMachineStateSnapshot().A == 5, "A = " + m.getMachineStateSnapshot().A);
    }

    static void outOfBoundsStops() {
        MaquinaSic m = new MaquinaSic();
        m.compilar("031013 880000 4F0000", true); // +LDA 5000
        m.run();
        check(m.getMachineStateSnapshot().executionEnded, "should have ended");
    }

    static void unknownOpcode() {
        MaquinaSic m = new MaquinaSic();
        m.compilar("F00000", true);
        m.run();
        check(m.getMachineStateSnapshot().executionEnded, "should have ended");
    }

    static void endlessLoopCut() {
        MaquinaSic m = new MaquinaSic();
        m.compilar("3F2FFF", true); // J to itself
        m.run();
        check(m.getMachineStateSnapshot().executionEnded, "run() must return");
    }

    static void tixOverflow() throws Exception {
        MaquinaSic m = new MaquinaSic();
        m.compilar("2D0000 4F0000", true); // TIX #0
        registers(m)[1].setIntVal(0x7FFFFF); // X = max positive; X+1 wraps to -8388608
        m.step();
        Snapshot s = m.getMachineStateSnapshot();
        check(s.X == -8388608, "X = " + s.X);
        check(s.cc == Condicional.Menor, "CC = " + s.cc);
    }

    static void shiftlRotates() throws Exception {
        MaquinaSic m = new MaquinaSic();
        m.compilar("A40000", true); // SHIFTL A,1
        registers(m)[0].setIntVal(0x800000);
        m.step();
        check((m.getMachineStateSnapshot().A & 0xFFFFFF) == 1, "A = " + m.getMachineStateSnapshot().A);
    }

    static void rsubEnds() {
        Snapshot s = runWords("4F0000");
        check(s.executionEnded && s.PC == -1, "PC = " + s.PC);
    }

    // ---- helpers ----

    private static Snapshot runWords(String words) {
        MaquinaSic m = new MaquinaSic();
        m.compilar(words, true);
        m.run();
        return m.getMachineStateSnapshot();
    }

    private static Registrador[] registers(MaquinaSic m) throws Exception {
        Field f = MaquinaSic.class.getDeclaredField("registradores");
        f.setAccessible(true);
        return (Registrador[]) f.get(m);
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
