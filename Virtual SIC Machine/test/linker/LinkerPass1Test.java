package linker;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Testes sem dependências (o projeto não tem JUnit no classpath) da Parte 2:
 * ObjectFileParser, LinkerPass1 e MapFileWriter.
 * Rodar com: java -cp build/classes;build/test/classes linker.LinkerPass1Test
 * (no Linux/macOS use ':' no lugar de ';').
 */
public class LinkerPass1Test {

    private static int passed = 0;
    private static int failed = 0;

    // Exemplo oficial do PDF da Parte 2 (o mesmo de src/linker/test-material).
    static final String MAIN_OBJ = """
            H MAIN 000000 00000C
            D MAIN 000000 r
            U DADO_EXT 000002 W24 +
            U SOMA 000007 A20 +
            T 000000 000003 000005:a 000000:r:W24 000002:a
            T 000005 000007 172FFE:a 032FF9:a 4B1000:a 000000:a 0F2FF9:a 0B2FF9:a 4F0000:a
            E 000005
            """;

    static final String MATH_OBJ = """
            H MATH 000000 000004
            D MATH 000000 r
            D SOMA 000002 r
            D DADO_EXT 000000 r
            T 000000 000004 000001:a 000000:r:W24 1B2FFD:a 4F0000:a
            E
            """;

    public static void main(String[] args) {
        // parser
        run("parser: cabeçalho H do MAIN", LinkerPass1Test::parseHeader);
        run("parser: definições D", LinkerPass1Test::parseDefinitions);
        run("parser: usos U", LinkerPass1Test::parseUses);
        run("parser: blocos T com a e r:TIPO", LinkerPass1Test::parseTextBlocks);
        run("parser: E com e sem endereço", LinkerPass1Test::parseEnd);
        run("parser: ignora linhas vazias, comentários e CRLF", LinkerPass1Test::parseBlankAndComments);
        run("parser: lê os arquivos de test-material", LinkerPass1Test::parseFilesFromDisk);
        run("parser: rejeita arquivo sem H", LinkerPass1Test::rejectNoHeader);
        run("parser: rejeita H que não é o primeiro", LinkerPass1Test::rejectHeaderNotFirst);
        run("parser: rejeita H repetido", LinkerPass1Test::rejectDuplicateHeader);
        run("parser: rejeita arquivo sem E", LinkerPass1Test::rejectNoEnd);
        run("parser: rejeita conteúdo depois do E", LinkerPass1Test::rejectAfterEnd);
        run("parser: rejeita registro desconhecido", LinkerPass1Test::rejectUnknownRecord);
        run("parser: rejeita hex inválido ou sem 6 dígitos", LinkerPass1Test::rejectBadHex);
        run("parser: rejeita MODO inválido", LinkerPass1Test::rejectBadMode);
        run("parser: rejeita TIPO e SINAL inválidos", LinkerPass1Test::rejectBadUse);
        run("parser: rejeita QTD diferente do nº de words", LinkerPass1Test::rejectBadCount);
        run("parser: rejeita word malformada", LinkerPass1Test::rejectBadWord);
        run("parser: rejeita bloco T/uso fora do segmento", LinkerPass1Test::rejectOutOfSegment);
        run("parser: rejeita entrada fora do segmento", LinkerPass1Test::rejectEntryOutOfSegment);
        run("parser: mensagem cita arquivo e linha", LinkerPass1Test::errorMessageHasLine);
        run("parser: START != 0 é convertido para base 0", LinkerPass1Test::parseRebasesStart);
        run("parser: START != 0 igual ao mesmo módulo em START 0", LinkerPass1Test::parseRebaseMatchesStartZero);
        run("parser: START != 0 rejeita endereço antes do INICIO", LinkerPass1Test::rejectBeforeStart);
        // passagem 1
        run("pass1: exemplo do PDF (offsets)", LinkerPass1Test::pass1Offsets);
        run("pass1: exemplo do PDF (TSG)", LinkerPass1Test::pass1Tsg);
        run("pass1: exemplo do PDF (total e entrada)", LinkerPass1Test::pass1TotalAndEntry);
        run("pass1: ordem invertida muda offsets e entrada", LinkerPass1Test::pass1ReversedOrder);
        run("pass1: insere nome do módulo sem linha D", LinkerPass1Test::pass1InsertsModuleName);
        run("pass1: símbolo absoluto não soma offset", LinkerPass1Test::pass1AbsoluteSymbol);
        run("pass1: símbolo global duplicado", LinkerPass1Test::pass1DuplicateSymbol);
        run("pass1: nome de módulo repetido", LinkerPass1Test::pass1DuplicateModuleName);
        run("pass1: ponto de entrada ambíguo", LinkerPass1Test::pass1AmbiguousEntry);
        run("pass1: sem ponto de entrada vira 0", LinkerPass1Test::pass1DefaultEntry);
        run("pass1: lista vazia", LinkerPass1Test::pass1Empty);
        run("pass1: resultado é somente leitura", LinkerPass1Test::pass1ReadOnly);
        // mapa
        run("map: texto do exemplo", LinkerPass1Test::mapFormat);
        run("map: grava em arquivo", LinkerPass1Test::mapWrite);

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ---- auxiliares ----

    static ObjectModule parse(String text) {
        return new ObjectFileParser().parse(text, "teste.obj");
    }

    static Pass1Result linkExample() {
        return new LinkerPass1().run(List.of(parse(MAIN_OBJ), parse(MATH_OBJ)));
    }

    static void rejects(String text) {
        expect(LinkerException.class, () -> parse(text));
    }

    // ---- parser ----

    static void parseHeader() {
        ObjectModule m = parse(MAIN_OBJ);
        check(m.name().equals("MAIN"), "nome");
        check(m.startAddr() == 0, "início");
        check(m.length() == 0x0C, "tamanho");
    }

    static void parseDefinitions() {
        ObjectModule m = parse(MATH_OBJ);
        check(m.definitions().equals(List.of(
                new DefinitionEntry("MATH", 0, 'r'),
                new DefinitionEntry("SOMA", 2, 'r'),
                new DefinitionEntry("DADO_EXT", 0, 'r'))), "definições: " + m.definitions());
    }

    static void parseUses() {
        ObjectModule m = parse(MAIN_OBJ);
        check(m.uses().equals(List.of(
                new UseEntry("DADO_EXT", 2, FieldType.W24, '+'),
                new UseEntry("SOMA", 7, FieldType.A20, '+'))), "usos: " + m.uses());
    }

    static void parseTextBlocks() {
        ObjectModule m = parse(MAIN_OBJ);
        check(m.textBlocks().size() == 2, "dois blocos (RESW quebra o T)");
        TextBlock t0 = m.textBlocks().get(0);
        check(t0.startRelAddr() == 0 && t0.words().size() == 3, "bloco 0");
        check(t0.words().get(0).equals(new AnnotatedWord(5, false, null)), "000005:a");
        check(t0.words().get(1).equals(new AnnotatedWord(0, true, FieldType.W24)), "000000:r:W24");
        TextBlock t1 = m.textBlocks().get(1);
        check(t1.startRelAddr() == 5 && t1.words().size() == 7, "bloco 1");
        check(t1.words().get(2).value() == 0x4B1000, "+JSUB 1ª word");
        check(t1.words().get(6).value() == 0x4F0000, "RSUB");

        ObjectModule d = parse("H X 000000 000003\nT 000000 000003 000ABC:r:D12 012345:r:A20 FFFFFF:a\nE\n");
        List<AnnotatedWord> w = d.textBlocks().get(0).words();
        check(w.get(0).equals(new AnnotatedWord(0xABC, true, FieldType.D12)), "D12");
        check(w.get(1).equals(new AnnotatedWord(0x012345, true, FieldType.A20)), "A20");
        check(w.get(2).value() == 0xFFFFFF, "valor máximo");
    }

    static void parseEnd() {
        check(parse(MAIN_OBJ).entryPointRel() == 5, "E 000005");
        check(parse(MATH_OBJ).entryPointRel() == null, "E sem endereço = null");
    }

    static void parseBlankAndComments() {
        String text = "; comentário\r\n\r\nH MATH 000000 000004\r\n   \r\n"
                + "T 000000 000004 000001:a 000000:r:W24 1B2FFD:a 4F0000:a\r\nE\r\n\r\n";
        ObjectModule m = parse(text);
        check(m.name().equals("MATH") && m.textBlocks().size() == 1, "parse com CRLF");
    }

    static void parseFilesFromDisk() {
        Path dir = Path.of("src", "linker", "test-material");
        if (!Files.isDirectory(dir)) {
            throw new AssertionError("rode a partir da pasta 'Virtual SIC Machine' (não achei " + dir + ")");
        }
        List<ObjectModule> mods = new ObjectFileParser().parseFiles(
                List.of(dir.resolve("MAIN.obj"), dir.resolve("MATH.obj")));
        check(mods.get(0).equals(parse(MAIN_OBJ)), "MAIN.obj igual ao texto do PDF");
        check(mods.get(1).equals(parse(MATH_OBJ)), "MATH.obj igual ao texto do PDF");
        expect(LinkerException.class, () -> new ObjectFileParser().parseFile(dir.resolve("NAO_EXISTE.obj")));
    }

    static void rejectNoHeader() {
        rejects("");
        rejects("; só comentário\n");
    }

    static void rejectHeaderNotFirst() {
        rejects("D MAIN 000000 r\nH MAIN 000000 000001\nE\n");
    }

    static void rejectDuplicateHeader() {
        rejects("H A 000000 000001\nH B 000000 000001\nE\n");
        rejects("H A 000000\nE\n");
    }

    static void rejectNoEnd() {
        rejects("H A 000000 000001\nT 000000 000001 000000:a\n");
    }

    static void rejectAfterEnd() {
        rejects("H A 000000 000001\nE\nT 000000 000001 000000:a\n");
        rejects("H A 000000 000001\nE 000000 000000\n");
    }

    static void rejectUnknownRecord() {
        rejects("H A 000000 000001\nM 000000 06\nE\n");
    }

    static void rejectBadHex() {
        rejects("H A 00000G 000001\nE\n");
        rejects("H A 0 1\nE\n");
        rejects("H A 000000 000001\nT 000000 000001 1234567:a\nE\n");
    }

    static void rejectBadMode() {
        rejects("H A 000000 000001\nD X 000000 R\nE\n");
        rejects("H A 000000 000001\nD X 000000\nE\n");
    }

    static void rejectBadUse() {
        rejects("H A 000000 000001\nU X 000000 W12 +\nE\n");
        rejects("H A 000000 000001\nU X 000000 W24 *\nE\n");
        rejects("H A 000000 000001\nU X 000000 W24\nE\n");
    }

    static void rejectBadCount() {
        rejects("H A 000000 000003\nT 000000 000003 000001:a 000002:a\nE\n");
        rejects("H A 000000 000003\nT 000000 000001 000001:a 000002:a\nE\n");
    }

    static void rejectBadWord() {
        rejects("H A 000000 000001\nT 000000 000001 000001\nE\n");
        rejects("H A 000000 000001\nT 000000 000001 000001:r\nE\n");
        rejects("H A 000000 000001\nT 000000 000001 000001:a:W24\nE\n");
        rejects("H A 000000 000001\nT 000000 000001 000001:x\nE\n");
        rejects("H A 000000 000001\nT 000000 000001 000001:r:X99\nE\n");
    }

    static void rejectOutOfSegment() {
        rejects("H A 000000 000002\nT 000001 000002 000001:a 000002:a\nE\n");
        // A20 ocupa 2 words: um uso A20 na última word não cabe.
        rejects("H A 000000 000002\nU X 000001 A20 +\nE\n");
        rejects("H A 000000 000002\nD X 000005 r\nE\n");
    }

    static void rejectEntryOutOfSegment() {
        rejects("H A 000000 000002\nE 000002\n");
    }

    static void errorMessageHasLine() {
        try {
            new ObjectFileParser().parse("H A 000000 000001\nD X 000000 z\nE\n", "MOD.obj");
            throw new AssertionError("deveria ter lançado");
        } catch (LinkerException e) {
            check(e.getMessage().startsWith("MOD.obj linha 2:"), "mensagem: " + e.getMessage());
        }
    }

    // Formato que o Montador da Parte 1 gera para "START 100": tudo somado ao INICIO.
    static final String START_100_OBJ = """
            H A 000100 000005
            D A 000100 r
            D X 000101 r
            D K 000064 a
            U Q 000104 W24 +
            T 000100 000005 000101:r:W24 3F1001:r:A20 000000:a 032103:r:D12 000000:a
            E 000101
            """;

    static void parseRebasesStart() {
        ObjectModule m = parse(START_100_OBJ);
        check(m.startAddr() == 0x100, "startAddr original preservado");
        check(m.definitions().equals(List.of(
                new DefinitionEntry("A", 0, 'r'),
                new DefinitionEntry("X", 1, 'r'),
                new DefinitionEntry("K", 0x64, 'a'))), "D relativos rebaseados, absoluto intacto: " + m.definitions());
        check(m.uses().equals(List.of(new UseEntry("Q", 4, FieldType.W24, '+'))), "U rebaseado: " + m.uses());
        check(m.entryPointRel() == 1, "E rebaseado");
        TextBlock t = m.textBlocks().get(0);
        check(t.startRelAddr() == 0, "T começa em 0");
        List<AnnotatedWord> w = t.words();
        check(w.get(0).equals(new AnnotatedWord(0x000001, true, FieldType.W24)), "W24: 101 - 100 = 1");
        check(w.get(1).equals(new AnnotatedWord(0x3F1000, true, FieldType.A20)), "A20 1ª word: " + Integer.toHexString(w.get(1).value()));
        check(w.get(2).equals(new AnnotatedWord(0x000000, false, null)), "A20 2ª word");
        check(w.get(3).equals(new AnnotatedWord(0x032003, true, FieldType.D12)), "D12: 103 - 100 = 3");
        check(w.get(4).equals(new AnnotatedWord(0, false, null)), "word a intacta");
    }

    static void parseRebaseMatchesStartZero() {
        ObjectModule zero = parse("""
                H A 000000 000003
                D L 000001 r
                T 000000 000003 000002:r:W24 3F1000:r:A20 000000:a
                E 000001
                """);
        ObjectModule cem = parse("""
                H A 000100 000003
                D L 000101 r
                T 000100 000003 000102:r:W24 3F1001:r:A20 000000:a
                E 000101
                """);
        check(zero.definitions().equals(cem.definitions()), "D");
        check(zero.textBlocks().equals(cem.textBlocks()), "T");
        check(zero.entryPointRel().equals(cem.entryPointRel()), "E");
    }

    static void rejectBeforeStart() {
        rejects("H A 000100 000002\nT 0000FF 000001 000000:a\nE\n");
        rejects("H A 000100 000002\nD X 000050 r\nE\n");
        rejects("H A 000100 000002\nE 000000\n");
        // A20 relocável sem a 2ª word no mesmo bloco
        rejects("H A 000100 000002\nT 000100 000001 3F1001:r:A20\nE\n");
    }

    // ---- passagem 1 ----

    static void pass1Offsets() {
        Pass1Result r = linkExample();
        check(r.modules().size() == 2, "dois módulos");
        check(r.modules().get(0).module().name().equals("MAIN") && r.modules().get(0).segmentOffset() == 0, "MAIN em 0");
        check(r.modules().get(1).module().name().equals("MATH") && r.modules().get(1).segmentOffset() == 0x0C, "MATH em C");
    }

    static void pass1Tsg() {
        Map<String, SymbolEntry> tsg = linkExample().tsg();
        check(List.copyOf(tsg.keySet()).equals(List.of("MAIN", "MATH", "SOMA", "DADO_EXT")), "ordem: " + tsg.keySet());
        check(tsg.get("MAIN").equals(new SymbolEntry(0x00, 'r')), "MAIN");
        check(tsg.get("MATH").equals(new SymbolEntry(0x0C, 'r')), "MATH");
        check(tsg.get("SOMA").equals(new SymbolEntry(0x0E, 'r')), "SOMA");
        check(tsg.get("DADO_EXT").equals(new SymbolEntry(0x0C, 'r')), "DADO_EXT");
    }

    static void pass1TotalAndEntry() {
        Pass1Result r = linkExample();
        check(r.totalLength() == 0x10, "total = 0x10, veio " + r.totalLength());
        check(r.entryPointRel() == 0x05, "entrada = 0x05, veio " + r.entryPointRel());
    }

    static void pass1ReversedOrder() {
        Pass1Result r = new LinkerPass1().run(List.of(parse(MATH_OBJ), parse(MAIN_OBJ)));
        check(r.tsg().get("MATH").relAddr() == 0, "MATH em 0");
        check(r.tsg().get("SOMA").relAddr() == 2, "SOMA em 2");
        check(r.tsg().get("MAIN").relAddr() == 4, "MAIN em 4");
        check(r.entryPointRel() == 4 + 5, "entrada = offset do MAIN + 5");
        check(r.totalLength() == 0x10, "total igual");
    }

    static void pass1InsertsModuleName() {
        ObjectModule a = parse("H A 000000 000002\nE\n");
        ObjectModule b = parse("H B 000000 000003\nD Y 000001 r\nE\n");
        Pass1Result r = new LinkerPass1().run(List.of(a, b));
        check(r.tsg().get("A").equals(new SymbolEntry(0, 'r')), "A inserido");
        check(r.tsg().get("B").equals(new SymbolEntry(2, 'r')), "B inserido no offset");
        check(r.tsg().get("Y").equals(new SymbolEntry(3, 'r')), "Y = 2 + 1");
    }

    static void pass1AbsoluteSymbol() {
        ObjectModule a = parse("H A 000000 000005\nE\n");
        ObjectModule b = parse("H B 000000 000003\nD K 000064 a\nD R 000001 r\nE\n");
        Pass1Result r = new LinkerPass1().run(List.of(a, b));
        check(r.tsg().get("K").equals(new SymbolEntry(0x64, 'a')), "K absoluto inalterado");
        check(r.tsg().get("R").equals(new SymbolEntry(6, 'r')), "R relativo = 5 + 1");
    }

    static void pass1DuplicateSymbol() {
        ObjectModule a = parse("H A 000000 000002\nD X 000000 r\nE\n");
        ObjectModule b = parse("H B 000000 000002\nD X 000001 r\nE\n");
        try {
            new LinkerPass1().run(List.of(a, b));
            throw new AssertionError("deveria ter lançado");
        } catch (LinkerException e) {
            check(e.getMessage().equals("Símbolo global duplicado: X"), "mensagem: " + e.getMessage());
        }
    }

    static void pass1DuplicateModuleName() {
        expect(LinkerException.class, () -> new LinkerPass1().run(List.of(parse(MATH_OBJ), parse(MATH_OBJ))));
        // nome do módulo (sem linha D) colidindo com um símbolo de outro módulo
        ObjectModule a = parse("H A 000000 000002\nD SOMA 000000 r\nE\n");
        ObjectModule b = parse("H SOMA 000000 000002\nE\n");
        expect(LinkerException.class, () -> new LinkerPass1().run(List.of(a, b)));
    }

    static void pass1AmbiguousEntry() {
        ObjectModule a = parse("H A 000000 000002\nE 000001\n");
        ObjectModule b = parse("H B 000000 000002\nE 000000\n");
        try {
            new LinkerPass1().run(List.of(a, b));
            throw new AssertionError("deveria ter lançado");
        } catch (LinkerException e) {
            check(e.getMessage().equals("Ponto de entrada ambíguo no módulo: B"), "mensagem: " + e.getMessage());
        }
    }

    static void pass1DefaultEntry() {
        Pass1Result r = new LinkerPass1().run(List.of(parse(MATH_OBJ)));
        check(r.entryPointRel() == 0, "sem E com endereço -> 0");
        check(r.totalLength() == 4, "total");
    }

    static void pass1Empty() {
        expect(LinkerException.class, () -> new LinkerPass1().run(List.of()));
    }

    static void pass1ReadOnly() {
        Pass1Result r = linkExample();
        expect(UnsupportedOperationException.class, () -> r.tsg().put("Z", new SymbolEntry(0, 'r')));
        expect(UnsupportedOperationException.class, () -> r.modules().clear());
    }

    // ---- mapa ----

    static final String EXPECTED_MAP = """
            SEGMENTS
            MAIN     OFFSET=000000 LENGTH=00000C
            MATH     OFFSET=00000C LENGTH=000004

            TSG
            MAIN     000000 r
            MATH     00000C r
            SOMA     00000E r
            DADO_EXT 00000C r

            ENTRY_POINT_REL 000005
            TOTAL_LENGTH 000010
            """;

    static void mapFormat() {
        String map = new MapFileWriter().format(linkExample());
        check(map.equals(EXPECTED_MAP), "mapa diferente:\n" + map);
    }

    static void mapWrite() {
        try {
            Path tmp = Files.createTempFile("PROGRAMA", ".map");
            try {
                new MapFileWriter().write(linkExample(), tmp);
                check(Files.readString(tmp).equals(EXPECTED_MAP), "conteúdo do arquivo");
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    // ---- mini harness (igual ao de assembler.SymtabTest) ----

    private static void run(String name, Runnable test) {
        try {
            test.run();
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

    private static void expect(Class<? extends Throwable> type, Runnable r) {
        try {
            r.run();
        } catch (Throwable e) {
            if (type.isInstance(e)) {
                return;
            }
            throw new AssertionError("expected " + type.getSimpleName() + " but got " + e);
        }
        throw new AssertionError("expected " + type.getSimpleName() + " but nothing was thrown");
    }
}
