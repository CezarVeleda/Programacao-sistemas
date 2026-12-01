package linker;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Saída da Passagem 1, consumida pela Passagem 2 (Parte 3). A TSG mantém a ordem de inserção. */
public record Pass1Result(
        List<ModuleWithOffset> modules,
        Map<String, SymbolEntry> tsg,
        int totalLength,
        int entryPointRel
) {
    public Pass1Result {
        modules = List.copyOf(modules);
        tsg = Collections.unmodifiableMap(new LinkedHashMap<>(tsg));
    }
}
