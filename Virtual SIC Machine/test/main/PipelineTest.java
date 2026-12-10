package main;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import loader.LoaderException;
import virtualmachine.MaquinaSic;
import virtualmachine.Snapshot;

/**
 * End-to-end tests of the whole chain: .asm -> MacroProcessor -> Montador -> Linker (passes 1 and 2)
 * -> RelocatingLoader -> MaquinaSic (the project has no JUnit on the classpath).
 * Run with: java -cp build/classes main.PipelineTest
 */
public class PipelineTest {

    private static int passed = 0;
    private static int failed = 0;

    private static final String MAIN_ASM = String.join("\n",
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
            "         END    INICIO", "");

    private static final String MATH_ASM = String.join("\n",
            "MATH     START  0",
            "         EXTDEF SOMA, DADO_EXT",
            "DADO_EXT WORD   1",
            "PTR_LOC  WORD   DADO_EXT",
            "SOMA     ADD    DADO_EXT",
            "         RSUB", 
            "         END", "");

    public static void main(String[] args) {
        run("MAIN + MATH loaded at 0x10", () -> mainMath(0x10));
        run("MAIN + MATH loaded at 0x100 (relocation)", () -> mainMath(0x100));
        run("MAIN + MATH loaded at 0x0900 (addresses >= 2048)", () -> mainMath(0x900));
        run("module order does not change the result", PipelineTest::reversedOrder);
        run("program with macro call and call label", PipelineTest::macroProgram);
        run("program with WORD / BYTE / RESW data", PipelineTest::dataProgram);
        run("program with EQU and SHIFTL", PipelineTest::equAndShift);
        run("assembly error carries the line number", PipelineTest::assemblyError);
        run("load address outside memory is rejected", PipelineTest::loadOutsideMemory);

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ---- tests ----

    static void mainMath(int progAddr) throws IOException {
        MaquinaSic vm = new MaquinaSic();
        Snapshot s = runPipeline(vm, progAddr, MAIN_ASM, MATH_ASM);
        check(s.executionEnded && s.PC == -1, "program should end through RSUB, PC=" + s.PC);
        check(s.A == 6, "A = " + s.A + " (5 + 1 expected)");
        check(s.memory[progAddr + 3] == 6, "RES = " + s.memory[progAddr + 3]);
        check(s.memory[progAddr + 1] == progAddr, "PTR_V1 must hold the relocated address of VALOR1");
    }

    static void reversedOrder() throws IOException {
        // MATH first: MAIN is the second module (offset 4) and still owns the entry point
        Snapshot s = runPipeline(new MaquinaSic(), 0x20, MATH_ASM, MAIN_ASM);
        check(s.A == 6, "A = " + s.A);
    }

    static void macroProgram() throws IOException {
        Snapshot s = runPipeline(new MaquinaSic(), 0x10, String.join("\n",
                "SOMA2    MACRO  &A,&B",
                "         LDA    &A",
                "         ADD    &B",
                "         MEND",
                "P        START  0",
                "INICIO   SOMA2  X1,X2",
                "         STA    R",
                "         RSUB",
                "X1       WORD   3",
                "X2       WORD   4",
                "R        RESW   1",
                "         END    INICIO", ""));
        check(s.A == 7, "A = " + s.A);
    }

    static void dataProgram() throws IOException {
        Snapshot s = runPipeline(new MaquinaSic(), 0x10, String.join("\n",
                "P        START  0",
                "INICIO   LDA    VAL",
                "         ADD    VAL2",
                "         STA    RES",
                "         RSUB",
                "VAL      WORD   10",
                "VAL2     WORD   32",
                "RES      RESW   1",
                "TXT      BYTE   C'AB'",
                "         END    INICIO", ""));
        check(s.A == 42, "A = " + s.A);
        check(s.memory[0x10 + 7] == 0x414200, "BYTE word = " + Integer.toHexString(s.memory[0x10 + 7]));
    }

    static void equAndShift() throws IOException {
        Snapshot s = runPipeline(new MaquinaSic(), 0x10, String.join("\n",
                "P        START  0",
                "TAM      EQU    5",
                "INICIO   LDA    #TAM",
                "         SHIFTL A,4",
                "         RSUB",
                "         END    INICIO", ""));
        check(s.A == 0x50, "A = " + s.A);
    }

    static void assemblyError() throws IOException {
        try {
            runPipeline(new MaquinaSic(), 0x10, String.join("\n",
                    "P        START  0",
                    "         LDA    NOPE",
                    "         END", ""));
        } catch (RuntimeException e) {
            check(e.getMessage().contains("Linha 2"), e.getMessage());
            return;
        }
        throw new AssertionError("expected an assembly error");
    }

    static void loadOutsideMemory() throws IOException {
        try {
            runPipeline(new MaquinaSic(), 4090, MAIN_ASM, MATH_ASM);
        } catch (LoaderException e) {
            return;
        }
        throw new AssertionError("expected LoaderException");
    }

    // ---- helpers ----

    /** Runs the whole chain on the given sources and executes the loaded program to the end. */
    private static Snapshot runPipeline(MaquinaSic vm, int progAddr, String... sources) throws IOException {
        Path dir = Files.createTempDirectory("pipeline-test");
        try {
            List<Path> asmFiles = new ArrayList<>();
            for (int i = 0; i < sources.length; i++) {
                Path file = dir.resolve("MOD" + i + ".asm");
                Files.writeString(file, sources[i]);
                asmFiles.add(file);
            }
            new PipelineRunner().runPipeline(asmFiles, progAddr, dir.resolve("out"), vm);
            vm.run();
            return vm.getMachineStateSnapshot();
        } finally {
            deleteRecursively(dir);
        }
    }

    private static void deleteRecursively(Path dir) throws IOException {
        try (var paths = Files.walk(dir)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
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
