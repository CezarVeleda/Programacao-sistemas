package assembler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Monta o texto do arquivo objeto (.obj) de um módulo relocável.
 *
 * Todo valor numérico é escrito com exatamente 6 dígitos hexadecimais maiúsculos
 * (ver {@link #hex6(int)}). Ordem do arquivo: H, D..., U..., T..., E.
 *
 *   H NOME INICIO TAMANHO
 *   D SIMBOLO END_REL MODO            (MODO = r | a)
 *   U SIMBOLO END_REL TIPO SINAL      (TIPO = W24 | A20 | D12, SINAL = + | -)
 *   T END_REL QTD W1:M1 W2:M2 ...     (M = a | r:W24 | r:A20 | r:D12)
 *   E [END_EXEC_REL]
 */
public class ObjectModule {

    /** Máximo de words por registro T (o registro também é fechado por RESW/RESB). */
    public static final int MAX_WORDS_PER_T = 10;

    /** Uma word de 24 bits já em hexadecimal (6 dígitos) + modo de relocação. */
    public record Word(String hex, String mode) {
        @Override
        public String toString() {
            return hex + ":" + mode;
        }
    }

    private String headerLine = "";
    private final List<String> definitions = new ArrayList<>();
    private final Set<String> definedNames = new HashSet<>();
    private final List<String> uses = new ArrayList<>();
    private final List<String> textRecords = new ArrayList<>();
    private String endLine = "E";

    private final List<Word> currentWords = new ArrayList<>();
    private int currentStart;

    /** Formata qualquer valor como 6 dígitos hexadecimais maiúsculos (24 bits). */
    public static String hex6(int value) {
        return String.format("%06X", value & 0xFFFFFF);
    }

    public void reset() {
        headerLine = "";
        definitions.clear();
        definedNames.clear();
        uses.clear();
        textRecords.clear();
        currentWords.clear();
        currentStart = 0;
        endLine = "E";
    }

    /** H NOME INICIO TAMANHO */
    public void header(String name, int start, int length) {
        headerLine = "H " + name + " " + hex6(start) + " " + hex6(length);
    }

    /** D SIMBOLO END_REL MODO — ignora símbolos já definidos (ex.: EXTDEF repetindo o nome do módulo). */
    public void addDefinition(String symbol, int address, boolean relative) {
        if (definedNames.add(symbol)) {
            definitions.add("D " + symbol + " " + hex6(address) + " " + (relative ? "r" : "a"));
        }
    }

    /** U SIMBOLO END_REL TIPO SINAL */
    public void addUse(String symbol, int address, String type, char sign) {
        uses.add("U " + symbol + " " + hex6(address) + " " + type + " " + sign);
    }

    /**
     * Acrescenta words ao registro T corrente, começando no endereço dado.
     * Abre um novo registro T se o endereço não for contíguo ou se o limite de
     * words passaria de {@link #MAX_WORDS_PER_T} (uma instrução nunca é partida).
     */
    public void addWords(int address, List<Word> words) {
        if (!currentWords.isEmpty()) {
            boolean contiguous = address == currentStart + currentWords.size();
            if (!contiguous || currentWords.size() + words.size() > MAX_WORDS_PER_T) {
                closeTextRecord();
            }
        }
        if (currentWords.isEmpty()) {
            currentStart = address;
        }
        currentWords.addAll(words);
    }

    /** Fecha o registro T corrente (usado por RESW/RESB e no fim). Sem words pendentes não faz nada. */
    public void closeTextRecord() {
        if (currentWords.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("T ").append(hex6(currentStart)).append(' ').append(hex6(currentWords.size()));
        for (Word w : currentWords) {
            sb.append(' ').append(w);
        }
        textRecords.add(sb.toString());
        currentWords.clear();
    }

    /** E [END_EXEC_REL]; passe null para "E" puro. */
    public void end(Integer entryAddress) {
        endLine = (entryAddress == null) ? "E" : "E " + hex6(entryAddress);
    }

    /** Texto final do .obj (uma linha por registro, terminado por quebra de linha). */
    public String render() {
        closeTextRecord();
        StringBuilder sb = new StringBuilder();
        sb.append(headerLine).append('\n');
        for (String d : definitions) {
            sb.append(d).append('\n');
        }
        for (String u : uses) {
            sb.append(u).append('\n');
        }
        for (String t : textRecords) {
            sb.append(t).append('\n');
        }
        sb.append(endLine).append('\n');
        return sb.toString();
    }
}