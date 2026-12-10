package macroprocessor;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.List;

/**
 * Dependency-free tests for MacroProcessor (the project has no JUnit on the classpath).
 * Run with: java -cp build/classes macroprocessor.MacroProcessorTest
 */
public class MacroProcessorTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        run("expansion drops MEND and the definition", MacroProcessorTest::dropsMend);
        run("call label goes to the first expanded line", MacroProcessorTest::callLabelKept);
        run("call label of an empty macro moves on or becomes EQU *", MacroProcessorTest::emptyMacroLabel);
        run("macro call inside a macro", MacroProcessorTest::nestedCall);
        run("macro defined inside a macro", MacroProcessorTest::nestedDefinition);
        run("nested definition can be expanded twice", MacroProcessorTest::nestedDefinitionTwice);
        run("lines outside macros pass through", MacroProcessorTest::plainPassThrough);
        run("comment lines are kept", MacroProcessorTest::commentKept);
        run("unterminated macro is an error", MacroProcessorTest::unterminated);

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ---- tests ----

    static void dropsMend() throws IOException {
        List<String> out = expand(
                "SOMA2    MACRO  &A,&B",
                "         LDA    &A",
                "         ADD    &B",
                "         MEND",
                "P        START  0",
                "         SOMA2  X1,X2",
                "         END");
        check(out.size() == 4, "4 lines expected, got " + out);
        check(out.get(1).trim().startsWith("LDA") && out.get(1).contains("X1"), out.toString());
        check(out.get(2).trim().startsWith("ADD") && out.get(2).contains("X2"), out.toString());
        check(out.stream().noneMatch(l -> l.contains("MEND") || l.contains("MACRO")), out.toString());
    }

    static void callLabelKept() throws IOException {
        List<String> out = expand(
                "SOMA2    MACRO  &A",
                "         LDA    &A",
                "         MEND",
                "INICIO   SOMA2  X1");
        check(out.size() == 1, out.toString());
        check(out.get(0).startsWith("INICIO") && out.get(0).contains("LDA"), out.toString());
    }

    static void emptyMacroLabel() throws IOException {
        // The empty expansion has no line to carry the label: it moves to the next free line
        List<String> out = expand(
                "NADA     MACRO",
                "         MEND",
                "AQUI     NADA",
                "         RSUB");
        check(out.size() == 1 && out.get(0).startsWith("AQUI") && out.get(0).contains("RSUB"), out.toString());

        // ...and when that line has its own label, it becomes "AQUI EQU *"
        out = expand(
                "NADA     MACRO",
                "         MEND",
                "AQUI     NADA",
                "OUTRO    RSUB");
        check(out.size() == 2, out.toString());
        check(out.get(0).startsWith("AQUI") && out.get(0).contains("EQU") && out.get(0).contains("*"), out.toString());
        check(out.get(1).startsWith("OUTRO"), out.toString());
    }

    static void nestedCall() throws IOException {
        List<String> out = expand(
                "INC      MACRO  &V",
                "         LDA    &V",
                "         ADD    #1",
                "         STA    &V",
                "         MEND",
                "DUAS     MACRO  &W",
                "         INC    &W",
                "         INC    &W",
                "         MEND",
                "         DUAS   X1");
        check(out.size() == 6, "6 lines expected, got " + out);
        check(out.stream().noneMatch(l -> l.contains("MEND")), out.toString());
    }

    static void nestedDefinition() throws IOException {
        List<String> out = expand(
                "EXT      MACRO  &A",
                "INNER    MACRO  &B",
                "         LDA    &B",
                "         MEND",
                "         INNER  &A",
                "         MEND",
                "         EXT    X1");
        check(out.size() == 1, out.toString());
        check(out.get(0).trim().startsWith("LDA") && out.get(0).contains("X1"), out.toString());
    }

    static void nestedDefinitionTwice() throws IOException {
        List<String> out = expand(
                "EXT      MACRO  &A",
                "INNER    MACRO  &B",
                "         LDA    &B",
                "         MEND",
                "         INNER  &A",
                "         MEND",
                "         EXT    X1",
                "         EXT    X2");
        check(out.size() == 2, out.toString());
        check(out.get(0).contains("X1") && out.get(1).contains("X2"), out.toString());
    }

    static void plainPassThrough() throws IOException {
        List<String> out = expand(
                "P        START  0",
                "         LDA    X",
                "X        WORD   1",
                "         END");
        check(out.size() == 4, out.toString());
    }

    static void commentKept() throws IOException {
        List<String> out = expand(
                ". comment line",
                "         RSUB");
        check(out.get(0).equals(". comment line"), out.toString());
    }

    static void unterminated() {
        try {
            expand("M        MACRO", "         LDA    X");
        } catch (IllegalStateException e) {
            return;
        } catch (IOException e) {
            throw new AssertionError("unexpected " + e);
        }
        throw new AssertionError("expected IllegalStateException");
    }

    // ---- helpers ----

    private static List<String> expand(String... lines) throws IOException {
        StringWriter sw = new StringWriter();
        try (BufferedReader in = new BufferedReader(new StringReader(String.join("\n", lines)));
             BufferedWriter out = new BufferedWriter(sw)) {
            new MacroProcessor().process(in, out);
        }
        return Arrays.asList(sw.toString().split("\\R"));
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
