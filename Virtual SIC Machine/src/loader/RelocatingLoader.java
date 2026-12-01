package loader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import linker.ExecMode;
import linker.ExecutableImage;
import linker.FieldType;
import linker.WordBitUtils;
import virtualmachine.Maquina;

public class RelocatingLoader {

    private final ExecutableFileParser parser;

    public RelocatingLoader() {
        this.parser = new ExecutableFileParser();
    }

    public LoadResult load(Path exeFile, int progAddr, Maquina vm) throws IOException {
        ExecutableImage img = parser.parse(exeFile);
        return load(img, progAddr, vm);
    }

    public LoadResult load(ExecutableImage img, Maquina vm) {
        return load(img, 0, vm);
    }

    public LoadResult load(ExecutableImage img, int progAddr, Maquina vm) {
        if (img == null) {
            throw new LoaderException("ExecutableImage não pode ser nulo.");
        }
        if (vm == null) {
            throw new LoaderException("Instância da VM não pode ser nula.");
        }
        if (img.mode() == null) {
            throw new LoaderException("Modo de execução do executável não definido.");
        }
        if (img.code() == null || img.code().length != img.length()) {
            throw new LoaderException("Tamanho do vetor de código inconsistente com LENGTH.");
        }
        if (img.length() <= 0) {
            throw new LoaderException("Executável vazio: LENGTH deve ser maior que zero.");
        }

        // 1. Interpretar modo do executável
        int loadAddr;
        int relocConst;
        int execAddr;

        if (img.mode() == ExecMode.ABSOLUTE) {
            if (img.loadAddr() == null) {
                throw new LoaderException("LOAD_ADDR obrigatório para executável em MODE ABSOLUTE.");
            }
            loadAddr = img.loadAddr();
            relocConst = 0;
            execAddr = img.entryPoint();
        } else {
            loadAddr = progAddr;
            relocConst = progAddr;
            execAddr = loadAddr + img.entryPoint();
        }

        // 2. Validar alocação de memória e ponto de entrada
        int memSize = vm.getMemorySizeWords();
        if (loadAddr < 0 || (long) loadAddr + img.length() > memSize) {
            throw new LoaderException(
                "Programa excede a memória disponível da VM (" + memSize + " words)."
            );
        }

        int endAddr = loadAddr + img.length() - 1;
        if (execAddr < loadAddr || execAddr > endAddr) {
            throw new LoaderException(
                String.format(
                    "Ponto de entrada (0x%06X) fora da faixa alocada [0x%06X..0x%06X].",
                    execAddr, loadAddr, endAddr
                )
            );
        }

        // 3. Aplicar relocação em buffer local (preserva ExecutableImage original)
        int[] relocated = img.code().clone();
        if (relocConst != 0 && img.relocMap() != null) {
            for (Map.Entry<Integer, FieldType> entry : img.relocMap().entrySet()) {
                Integer idx = entry.getKey();
                FieldType fieldType = entry.getValue();

                if (idx == null || fieldType == null) {
                    throw new LoaderException("Entrada nula encontrada no RELOC_MAP.");
                }
                if (idx < 0 || idx >= relocated.length) {
                    throw new LoaderException(
                        "Índice fora dos limites no RELOC_MAP: " + idx
                    );
                }

                try {
                    WordBitUtils.applyDelta(relocated, idx, fieldType, relocConst, '+');
                } catch (IllegalArgumentException ex) {
                    throw new LoaderException("Falha ao aplicar relocação no índice " + idx + ": " + ex.getMessage(), ex);
                }
            }
        }

        // 4. Carregar na VM e transferir controle (preservando L = -1 de resetar())
        vm.resetar();
        for (int i = 0; i < relocated.length; i++) {
            vm.carregarPalavra(loadAddr + i, relocated[i]);
        }
        vm.setPC(execAddr);

        return new LoadResult(loadAddr, endAddr, execAddr);
    }
}