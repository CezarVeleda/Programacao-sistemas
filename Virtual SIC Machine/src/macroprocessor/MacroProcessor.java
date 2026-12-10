package macroprocessor;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Stack;

public class MacroProcessor {

    private boolean expanding;
    private NamTab namTab;
    private DefTab defTab;
    private ArgTab argTab;
    private Stack<Integer> defTabPointers;
    /** Rótulo da linha de chamada, ainda não escrito: vai para a primeira linha expandida. */
    private String pendingLabel;

    public MacroProcessor() {
        this.expanding = false;
        this.namTab = new NamTab();
        this.defTab = new DefTab();
        this.argTab = new ArgTab();
        this.defTabPointers = new Stack<>();
    }

    public void define(BufferedReader input, ParsedLine initialLine) throws IOException {
        String macroName = initialLine.getLabel();
        if (macroName == null || macroName.isBlank()) {
            throw new IllegalArgumentException("Erro: Diretiva MACRO sem nome (label) definido.");
        }

        int startIndex = defTab.getCurrentSize();
        if (expanding && namTab.contains(macroName)) {
            // Macro aninhada: cada expansão da macro externa a define de novo
            namTab.redefineMacro(macroName, startIndex);
        } else {
            namTab.addMacro(macroName, startIndex);
        }

        Map<String, String> formalParamsMap = buildFormalParamsMap(initialLine.getOperands());
        int level = 1;

        while (level > 0) {
            String rawLine = nextDefinitionLine(input);
            if (rawLine == null) {
                throw new IllegalStateException("Erro: Fim de arquivo inesperado antes do MEND da macro " + macroName);
            }

            ParsedLine currentLine = new ParsedLine(rawLine);
            String opcode = currentLine.getOpcode();

            if ("MACRO".equalsIgnoreCase(opcode)) {
                level++;
            } else if ("MEND".equalsIgnoreCase(opcode)) {
                level--;
            }

            String parameterizedLine = replaceFormalParameters(rawLine, formalParamsMap);
            defTab.addLine(parameterizedLine);
        }

        int endIndex = defTab.getCurrentSize() - 1;
        namTab.setEndIndex(macroName, endIndex);
    }

    /**
     * Próxima linha de uma definição de macro. Durante uma expansão a definição aninhada vem
     * da DEFTAB (com os argumentos já substituídos), não do arquivo de entrada. Aqui não se
     * aplica a regra de parada no MEND: o MEND da definição interna não encerra a expansão.
     */
    private String nextDefinitionLine(BufferedReader input) throws IOException {
        if (!expanding) {
            return input.readLine();
        }
        int pointer = defTabPointers.pop();
        String rawDefLine = defTab.getLine(pointer);
        defTabPointers.push(pointer + 1);
        return argTab.substitute(rawDefLine);
    }

    public void expand(ParsedLine callLine) {
        this.expanding = true;
        argTab.pushContext(callLine.getOperands());

        String macroName = callLine.getOpcode();
        NamTab.MacroInfo info = namTab.getMacro(macroName);
        if (info == null) {
            throw new IllegalArgumentException("Erro: Macro não encontrada na NamTab: " + macroName);
        }

        defTabPointers.push(info.startIndex);
    }

    private Map<String, String> buildFormalParamsMap(String[] operands) {
        Map<String, String> paramMap = new HashMap<>();
        if (operands == null) {
            return paramMap;
        }

        for (int i = 0; i < operands.length; i++) {
            String param = operands[i].trim();
            if (!param.isEmpty()) {
                String key = param.startsWith("&") ? param : "&" + param;
                paramMap.put(key, "?" + (i + 1));
            }
        }
        return paramMap;
    }

    private String replaceFormalParameters(String line, Map<String, String> paramMap) {
        if (paramMap.isEmpty()) {
            return line;
        }

        List<String> keys = new ArrayList<>(paramMap.keySet());
        keys.sort(Comparator.comparingInt(String::length).reversed());

        String result = line;
        for (String param : keys) {
            result = result.replace(param, paramMap.get(param));
        }
        return result;
    }

    /**
     * Multiplexador de leitura: resolve a origem da próxima linha.
     * Mascara a complexidade da expansão para o método process().
     */
    private ParsedLine getLine(BufferedReader input) throws IOException {
        // 1. Se expanding == true (Modo de Expansão)
        if (this.expanding) {
            int currentPointer = defTabPointers.pop();
            String rawDefLine = defTab.getLine(currentPointer);

            defTabPointers.push(currentPointer + 1);

            String substitutedLine = argTab.substitute(rawDefLine);

            ParsedLine parsedSubLine = new ParsedLine(substitutedLine);

            // Condição de Parada: o MEND encerra a expansão e não vai para a saída
            if ("MEND".equalsIgnoreCase(parsedSubLine.getOpcode())) {
                defTabPointers.pop(); 
                argTab.popContext();  
                
                if (defTabPointers.isEmpty()) {
                    this.expanding = false; // Altera expanding para false se a pilha ficar vazia
                }
                return getLine(input);
            }

            // Retorna a linha processada
            return parsedSubLine;
        }

        // 2. Se expanding == false (Modo de Cópia / Leitura Direta)
        String rawInputLine = input.readLine();
        if (rawInputLine == null) {
            return null; // Fim do arquivo
        }

        // Converte e retorna como ParsedLine
        return new ParsedLine(rawInputLine);
    }

    /**
     * Laço principal do programa (Motor).
     * Opera no "Modo Normal" (Modo de Cópia) por padrão.
     */
    public void process(BufferedReader input, java.io.BufferedWriter output) throws IOException {
        ParsedLine currentLine;

        pendingLabel = null;

        // Enquanto a linha retornada por getLine(input) não for nula
        while ((currentLine = getLine(input)) != null) {
            String opcode = currentLine.getOpcode();

            // Ignora processamento profundo se for apenas comentário ou linha vazia
            if (opcode == null) {
                 output.write(currentLine.reconstructLine());
                 output.newLine();
                 continue;
            }

            if ("MACRO".equalsIgnoreCase(opcode)) {
                define(input, currentLine);
            } 
            
            else if (namTab.contains(opcode)) {
                if (currentLine.hasLabel()) {
                    flushPendingLabel(output);
                    pendingLabel = currentLine.getLabel();
                }
                expand(currentLine);
            } 
            
            else {
                writeLine(currentLine, output);
            }
        }
        flushPendingLabel(output); // chamada de macro sem corpo: o rótulo ainda precisa existir
    }

    /** Escreve a linha; se houver rótulo pendente de uma chamada de macro, ele vai nesta linha. */
    private void writeLine(ParsedLine line, BufferedWriter output) throws IOException {
        if (pendingLabel != null) {
            if (!line.hasLabel()) {
                line = new ParsedLine(pendingLabel + " " + line.reconstructLine().strip());
                pendingLabel = null;
            } else {
                flushPendingLabel(output);
            }
        }
        output.write(line.reconstructLine());
        output.newLine(); // Garante a quebra de linha no arquivo de destino
    }

    /** Sem linha para receber o rótulo da chamada, ele vira "ROTULO EQU *". */
    private void flushPendingLabel(BufferedWriter output) throws IOException {
        if (pendingLabel != null) {
            output.write(new ParsedLine(pendingLabel + " EQU *").reconstructLine());
            output.newLine();
            pendingLabel = null;
        }
    }
}