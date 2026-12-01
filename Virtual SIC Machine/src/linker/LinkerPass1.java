package linker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Passagem 1 do Ligador (slides): dá a cada módulo um offset no programa ligado e unifica as
 * Tabelas de Definições de todos os módulos na Tabela de Símbolos Globais (TSG).
 *
 * Os módulos ficam um atrás do outro, na ordem recebida: o 1º começa em 0, o 2º logo depois do
 * fim do 1º, e assim por diante. Um símbolo relativo ('r') passa a valer offset + endereço
 * relativo; um absoluto ('a') não muda.
 */
public class LinkerPass1 {

    public Pass1Result run(List<ObjectModule> modules) {
        if (modules == null || modules.isEmpty()) {
            throw new LinkerException("Nenhum módulo objeto para ligar");
        }

        int segmentOffset = 0;
        Integer entryPointRel = null;
        Map<String, SymbolEntry> tsg = new LinkedHashMap<>();
        List<ModuleWithOffset> ordered = new ArrayList<>();

        for (ObjectModule mod : modules) {
            ordered.add(new ModuleWithOffset(mod, segmentOffset));

            // O nome do módulo sempre é global. Se o .obj não trouxe "D <NOME> 000000 r", insere aqui.
            boolean nameDefined = mod.definitions().stream()
                    .anyMatch(d -> d.symbol().equals(mod.name()));
            if (!nameDefined) {
                addSymbol(tsg, mod.name(), new SymbolEntry(segmentOffset, 'r'));
            }

            for (DefinitionEntry def : mod.definitions()) {
                int globalAddr = (def.mode() == 'r') ? segmentOffset + def.relAddr() : def.relAddr();
                addSymbol(tsg, def.symbol(), new SymbolEntry(globalAddr, def.mode()));
            }

            if (mod.entryPointRel() != null) {
                if (entryPointRel != null) {
                    throw new LinkerException("Ponto de entrada ambíguo no módulo: " + mod.name());
                }
                entryPointRel = segmentOffset + mod.entryPointRel();
            }

            segmentOffset += mod.length();
        }

        if (entryPointRel == null) {
            entryPointRel = 0;
        }
        return new Pass1Result(ordered, tsg, segmentOffset, entryPointRel);
    }

    private static void addSymbol(Map<String, SymbolEntry> tsg, String symbol, SymbolEntry entry) {
        if (tsg.containsKey(symbol)) {
            throw new LinkerException("Símbolo global duplicado: " + symbol);
        }
        tsg.put(symbol, entry);
    }
}
