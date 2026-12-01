package linker;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Lê arquivos objeto (.obj) gerados pelo Montador (Parte 1) e os converte em ObjectModule.
 *
 * Formato (um registro por linha, campos separados por espaço, números com 6 dígitos hex):
 *   H NOME INICIO TAMANHO          sempre a primeira linha, única
 *   D SIMBOLO END_REL MODO         MODO = r | a
 *   U SIMBOLO END_REL TIPO SINAL   TIPO = W24 | A20 | D12, SINAL = + | -
 *   T END_REL QTD W1:M1 ...        M = a | r:TIPO, exatamente QTD words
 *   E [END_EXEC_REL]               sempre a última linha
 *
 * Linhas em branco e comentários iniciados por ';' são ignorados.
 * Qualquer linha fora do formato gera LinkerException com o nome do arquivo e o número da linha.
 *
 * Módulo com START diferente de 0: o Montador (Parte 1) escreve os endereços de D, U, T e E, e o
 * conteúdo das words r, já somados ao INICIO (ex.: START 100 gera "T 000100 ..."). A Passagem 1 e
 * a Passagem 2 (Parte 3) trabalham com endereços contados a partir de 0, então o parser subtrai o
 * INICIO de tudo isso e devolve o módulo como se fosse START 0. O valor original continua em
 * ObjectModule.startAddr, só para consulta.
 */
public class ObjectFileParser {

    private static final Pattern HEX6 = Pattern.compile("[0-9A-Fa-f]{6}");

    /** Lê um arquivo .obj do disco. */
    public ObjectModule parseFile(Path path) {
        try {
            String text = Files.readString(path, StandardCharsets.UTF_8);
            return parse(text, path.getFileName().toString());
        } catch (IOException e) {
            throw new LinkerException("Não foi possível ler " + path + ": " + e.getMessage());
        }
    }

    /** Lê vários .obj mantendo a ordem (a ordem define os offsets na Passagem 1). */
    public List<ObjectModule> parseFiles(List<Path> paths) {
        List<ObjectModule> modules = new ArrayList<>();
        for (Path p : paths) {
            modules.add(parseFile(p));
        }
        return modules;
    }

    /**
     * Converte o texto de um .obj em ObjectModule.
     *
     * @param sourceName nome usado nas mensagens de erro (ex.: "MAIN.obj")
     */
    public ObjectModule parse(String text, String sourceName) {
        String name = null;
        int startAddr = 0;
        int length = 0;
        List<DefinitionEntry> definitions = new ArrayList<>();
        List<UseEntry> uses = new ArrayList<>();
        List<TextBlock> textBlocks = new ArrayList<>();
        Integer entryPointRel = null;
        boolean seenE = false;

        String[] lines = text.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            Ctx ctx = new Ctx(sourceName, i + 1);
            String line = lines[i].strip();
            if (line.isEmpty() || line.startsWith(";")) {
                continue;
            }
            if (seenE) {
                throw ctx.error("conteúdo depois do registro E");
            }
            String[] tok = line.split("\\s+");
            String rec = tok[0];

            if (name == null && !rec.equals("H")) {
                throw ctx.error("o primeiro registro deve ser H");
            }

            switch (rec) {
                case "H" -> {
                    if (name != null) {
                        throw ctx.error("registro H repetido");
                    }
                    ctx.expectTokens(tok, 4, "H <NOME> <INICIO> <TAMANHO>");
                    name = tok[1];
                    startAddr = ctx.hex(tok[2], "INICIO");
                    length = ctx.hex(tok[3], "TAMANHO");
                }
                case "D" -> {
                    ctx.expectTokens(tok, 4, "D <SIMBOLO> <END_REL> <MODO>");
                    int addr = ctx.hex(tok[2], "END_REL");
                    char mode = ctx.mode(tok[3]);
                    if (mode == 'r') {
                        addr = ctx.rebase(addr, startAddr, "símbolo " + tok[1]);
                    }
                    if (mode == 'r' && addr > length) {
                        throw ctx.error("símbolo " + tok[1] + " fora do segmento (" + hex(addr)
                                + " > tamanho " + hex(length) + ")");
                    }
                    definitions.add(new DefinitionEntry(tok[1], addr, mode));
                }
                case "U" -> {
                    ctx.expectTokens(tok, 5, "U <SIMBOLO> <END_REL> <TIPO> <SINAL>");
                    int addr = ctx.rebase(ctx.hex(tok[2], "END_REL"), startAddr, "uso de " + tok[1]);
                    FieldType type = ctx.fieldType(tok[3]);
                    char sign = ctx.sign(tok[4]);
                    ctx.checkInside(addr, type == FieldType.A20 ? 2 : 1, length, "uso de " + tok[1]);
                    uses.add(new UseEntry(tok[1], addr, type, sign));
                }
                case "T" -> {
                    if (tok.length < 3) {
                        throw ctx.error("esperado T <END_REL> <QTD> <W1>:<M1> ...");
                    }
                    int addr = ctx.rebase(ctx.hex(tok[1], "END_REL"), startAddr, "bloco T");
                    int qtd = ctx.hex(tok[2], "QTD");
                    if (tok.length - 3 != qtd) {
                        throw ctx.error("QTD = " + qtd + " mas o registro tem " + (tok.length - 3) + " words");
                    }
                    ctx.checkInside(addr, qtd, length, "bloco T");
                    List<AnnotatedWord> words = new ArrayList<>(qtd);
                    for (int w = 3; w < tok.length; w++) {
                        words.add(ctx.word(tok[w]));
                    }
                    textBlocks.add(new TextBlock(addr, ctx.rebaseWords(words, startAddr)));
                }
                case "E" -> {
                    if (tok.length > 2) {
                        throw ctx.error("esperado E [END_EXEC_REL]");
                    }
                    if (tok.length == 2) {
                        entryPointRel = ctx.rebase(ctx.hex(tok[1], "END_EXEC_REL"), startAddr, "ponto de entrada");
                        if (entryPointRel >= length) {
                            throw ctx.error("ponto de entrada " + hex(entryPointRel)
                                    + " fora do segmento (tamanho " + hex(length) + ")");
                        }
                    }
                    seenE = true;
                }
                default -> throw ctx.error("tipo de registro desconhecido '" + rec + "'");
            }
        }

        if (name == null) {
            throw new LinkerException(sourceName + ": arquivo vazio ou sem registro H");
        }
        if (!seenE) {
            throw new LinkerException(sourceName + ": registro E ausente no fim do arquivo");
        }
        return new ObjectModule(name, startAddr, length, definitions, uses, textBlocks, entryPointRel);
    }

    private static String hex(int v) {
        return String.format("%06X", v & 0xFFFFFF);
    }

    /** Arquivo + linha atual, só para montar mensagens de erro e validar campos. */
    private record Ctx(String source, int lineNo) {

        LinkerException error(String msg) {
            return new LinkerException(source + " linha " + lineNo + ": " + msg);
        }

        void expectTokens(String[] tok, int n, String syntax) {
            if (tok.length != n) {
                throw error("esperado " + syntax);
            }
        }

        int hex(String s, String field) {
            if (!HEX6.matcher(s).matches()) {
                throw error(field + " deve ter 6 dígitos hex, veio '" + s + "'");
            }
            return Integer.parseInt(s, 16);
        }

        char mode(String s) {
            if (!s.equals("r") && !s.equals("a")) {
                throw error("MODO deve ser 'r' ou 'a', veio '" + s + "'");
            }
            return s.charAt(0);
        }

        char sign(String s) {
            if (!s.equals("+") && !s.equals("-")) {
                throw error("SINAL deve ser '+' ou '-', veio '" + s + "'");
            }
            return s.charAt(0);
        }

        FieldType fieldType(String s) {
            try {
                return FieldType.valueOf(s);
            } catch (IllegalArgumentException e) {
                throw error("TIPO deve ser W24, A20 ou D12, veio '" + s + "'");
            }
        }

        /** "HEX:a" ou "HEX:r:TIPO". */
        AnnotatedWord word(String s) {
            String[] parts = s.split(":", -1);
            int value = hex(parts[0], "word");
            if (parts.length == 2 && parts[1].equals("a")) {
                return new AnnotatedWord(value, false, null);
            }
            if (parts.length == 3 && parts[1].equals("r")) {
                return new AnnotatedWord(value, true, fieldType(parts[2]));
            }
            throw error("word malformada '" + s + "' (esperado HEX:a ou HEX:r:TIPO)");
        }

        /** Converte um endereço escrito a partir do INICIO para um endereço a partir de 0. */
        int rebase(int addr, int startAddr, String what) {
            if (addr < startAddr) {
                throw error(what + " em " + ObjectFileParser.hex(addr) + " fica antes do INICIO ("
                        + ObjectFileParser.hex(startAddr) + ")");
            }
            return addr - startAddr;
        }

        /**
         * Tira o INICIO do campo relocável de cada word r (W24, D12 ou o par de words do A20),
         * usando o WordBitUtils da Parte 3. Words a ficam como estão.
         */
        List<AnnotatedWord> rebaseWords(List<AnnotatedWord> words, int startAddr) {
            if (startAddr == 0) {
                return words;
            }
            int[] values = new int[words.size()];
            for (int i = 0; i < values.length; i++) {
                values[i] = words.get(i).value();
            }
            for (int i = 0; i < values.length; i++) {
                AnnotatedWord w = words.get(i);
                if (w.relocatable()) {
                    if (w.type() == FieldType.A20 && i + 1 >= values.length) {
                        throw error("word r:A20 no fim do bloco T, sem a 2ª word do Formato 4");
                    }
                    WordBitUtils.applyDelta(values, i, w.type(), startAddr, '-');
                }
            }
            List<AnnotatedWord> result = new ArrayList<>(values.length);
            for (int i = 0; i < values.length; i++) {
                AnnotatedWord w = words.get(i);
                result.add(new AnnotatedWord(values[i], w.relocatable(), w.type()));
            }
            return result;
        }

        /** Garante que as words [addr, addr + count) caibam no segmento. */
        void checkInside(int addr, int count, int length, String what) {
            if (addr + count > length) {
                throw error(what + " em " + ObjectFileParser.hex(addr) + " ultrapassa o tamanho do segmento ("
                        + ObjectFileParser.hex(length) + ")");
            }
        }
    }
}
