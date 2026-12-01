package linker;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Gera o arquivo de mapa (.map) a partir do resultado da Passagem 1. Exemplo:
 *
 * <pre>
 * SEGMENTS
 * MAIN     OFFSET=000000 LENGTH=00000C
 * MATH     OFFSET=00000C LENGTH=000004
 *
 * TSG
 * MAIN     000000 r
 * MATH     00000C r
 * SOMA     00000E r
 * DADO_EXT 00000C r
 *
 * ENTRY_POINT_REL 000005
 * TOTAL_LENGTH 000010
 * </pre>
 */
public class MapFileWriter {

    public String format(Pass1Result result) {
        int width = 0;
        for (ModuleWithOffset m : result.modules()) {
            width = Math.max(width, m.module().name().length());
        }
        for (String s : result.tsg().keySet()) {
            width = Math.max(width, s.length());
        }
        String col = "%-" + width + "s";

        StringBuilder sb = new StringBuilder();
        sb.append("SEGMENTS\n");
        for (ModuleWithOffset m : result.modules()) {
            sb.append(String.format(col + " OFFSET=%s LENGTH=%s\n",
                    m.module().name(), hex(m.segmentOffset()), hex(m.module().length())));
        }
        sb.append("\nTSG\n");
        for (Map.Entry<String, SymbolEntry> e : result.tsg().entrySet()) {
            sb.append(String.format(col + " %s %c\n",
                    e.getKey(), hex(e.getValue().relAddr()), e.getValue().mode()));
        }
        sb.append("\nENTRY_POINT_REL ").append(hex(result.entryPointRel())).append('\n');
        sb.append("TOTAL_LENGTH ").append(hex(result.totalLength())).append('\n');
        return sb.toString();
    }

    public void write(Pass1Result result, Path path) {
        try {
            Files.writeString(path, format(result), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new LinkerException("Não foi possível gravar " + path + ": " + e.getMessage());
        }
    }

    private static String hex(int v) {
        return String.format("%06X", v & 0xFFFFFF);
    }
}
