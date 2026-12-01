package linker;

import java.util.LinkedHashMap;
import java.util.Map;

public class LinkerPass2 {

    public ExecutableImage link(Pass1Result pass1) {
        if (pass1 == null) {
            throw new LinkerException("Resultado da Passagem 1 não pode ser nulo.");
        }

        int totalLength = pass1.totalLength();
        int[] linkedCode = new int[totalLength];
        FieldType[] relocTypes = new FieldType[totalLength];
        int[] relocCount = new int[totalLength];

        for (ModuleWithOffset item : pass1.modules()) {
            ObjectModule mod = item.module();
            int segmentOffset = item.segmentOffset();

            // Etapa A - Copiar blocos T sem relocar ainda
            for (TextBlock block : mod.textBlocks()) {
                for (int i = 0; i < block.words().size(); i++) {
                    int globalIdx = segmentOffset + block.startRelAddr() + i;
                    validarIndice(globalIdx, totalLength, mod.name());
                    AnnotatedWord word = block.words().get(i);
                    linkedCode[globalIdx] = word.value() & 0xFFFFFF;
                }
            }

            // Etapa B - Aplicar relocação inter-segmentos nas words locais 'r'
            for (TextBlock block : mod.textBlocks()) {
                for (int i = 0; i < block.words().size(); i++) {
                    AnnotatedWord word = block.words().get(i);
                    if (word.relocatable()) {
                        int globalIdx = segmentOffset + block.startRelAddr() + i;
                        WordBitUtils.applyDelta(linkedCode, globalIdx, word.type(), segmentOffset, '+');
                        registrarTipo(relocTypes, globalIdx, word.type());
                        relocCount[globalIdx] = 1;
                    }
                }
            }

            // Etapa C - Resolver Tabela de Uso (mod.uses())
            for (UseEntry use : mod.uses()) {
                SymbolEntry sym = pass1.tsg().get(use.symbol());
                if (sym == null) {
                    throw new LinkerException("Referência externa não resolvida: " + use.symbol());
                }

                int globalIdx = segmentOffset + use.relAddr();
                validarIndice(globalIdx, totalLength, mod.name());

                WordBitUtils.applyDelta(linkedCode, globalIdx, use.type(), sym.relAddr(), use.sign());

                if (sym.mode() == 'r') {
                    relocCount[globalIdx] += (use.sign() == '+') ? 1 : -1;
                    registrarTipo(relocTypes, globalIdx, use.type());
                }
            }
        }

        // Montar e validar o RELOC_MAP
        Map<Integer, FieldType> relocMap = new LinkedHashMap<>();
        for (int idx = 0; idx < totalLength; idx++) {
            if (relocCount[idx] == 0) {
                continue;
            }
            if (relocCount[idx] == 1) {
                relocMap.put(idx, relocTypes[idx]);
            } else {
                throw new LinkerException("Expressão de relocação inválida na posição " + idx);
            }
        }

        return new ExecutableImage(
            ExecMode.RELOCATABLE,
            null,
            pass1.entryPointRel(),
            totalLength,
            linkedCode,
            relocMap
        );
    }

    private void registrarTipo(FieldType[] relocTypes, int idx, FieldType novoTipo) {
        if (relocTypes[idx] != null && relocTypes[idx] != novoTipo) {
            throw new LinkerException(
                "Conflito de tipo de relocação na posição " + idx + ": " + relocTypes[idx] + " vs " + novoTipo
            );
        }
        relocTypes[idx] = novoTipo;
    }

    private void validarIndice(int idx, int totalLength, String moduleName) {
        if (idx < 0 || idx >= totalLength) {
            throw new LinkerException("Endereço fora dos limites no módulo " + moduleName + ": " + idx);
        }
    }
}