package loader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import linker.ExecMode;
import linker.ExecutableImage;
import linker.FieldType;

public class ExecutableFileParser {

    private enum Section {
        HEADER,
        CODE,
        RELOC_MAP,
        AFTER_END
    }

    public ExecutableImage parse(Path exeFile) throws IOException {
        if (exeFile == null) {
            throw new LoaderException("Caminho do arquivo .exe não pode ser nulo.");
        }
        List<String> lines = Files.readAllLines(exeFile, StandardCharsets.UTF_8);
        return parseLines(lines);
    }

    public ExecutableImage parse(String content) {
        if (content == null) {
            throw new LoaderException("Conteúdo do arquivo .exe não pode ser nulo.");
        }
        return parseLines(Arrays.asList(content.split("\\R", -1)));
    }

    private ExecutableImage parseLines(List<String> lines) {
        Section section = Section.HEADER;

        ExecMode mode = null;
        Integer loadAddr = null;
        Integer entryPoint = null;
        Integer length = null;

        int[] code = null;
        int codeIndex = 0;
        Map<Integer, FieldType> relocMap = new LinkedHashMap<>();

        int lineNum = 0;
        for (String rawLine : lines) {
            lineNum++;
            String line = stripComment(rawLine).trim();
            if (line.isEmpty()) {
                continue;
            }

            switch (section) {
                case HEADER -> {
                    if ("CODE".equalsIgnoreCase(line)) {
                        validateHeaders(mode, loadAddr, entryPoint, length);
                        code = new int[length];
                        section = Section.CODE;
                        break;
                    }

                    String[] parts = line.split("\\s+");
                    if (parts.length != 2) {
                        throw new LoaderException("Linha de cabeçalho inválida (linha " + lineNum + "): " + line);
                    }

                    String key = parts[0].toUpperCase(Locale.ROOT);
                    String value = parts[1];

                    switch (key) {
                        case "MODE" -> {
                            if (mode != null) {
                                throw new LoaderException("Cabeçalho MODE duplicado na linha " + lineNum + ".");
                            }
                            mode = parseMode(value, lineNum);
                        }
                        case "LOAD_ADDR" -> {
                            if (loadAddr != null) {
                                throw new LoaderException("Cabeçalho LOAD_ADDR duplicado na linha " + lineNum + ".");
                            }
                            loadAddr = parseHexInt(value, lineNum, "LOAD_ADDR");
                        }
                        case "ENTRY_POINT" -> {
                            if (entryPoint != null) {
                                throw new LoaderException("Cabeçalho ENTRY_POINT duplicado na linha " + lineNum + ".");
                            }
                            entryPoint = parseHexInt(value, lineNum, "ENTRY_POINT");
                        }
                        case "LENGTH" -> {
                            if (length != null) {
                                throw new LoaderException("Cabeçalho LENGTH duplicado na linha " + lineNum + ".");
                            }
                            length = parseHexInt(value, lineNum, "LENGTH");
                        }
                        default -> throw new LoaderException(
                            "Diretiva de cabeçalho desconhecida na linha " + lineNum + ": " + key
                        );
                    }
                }

                case CODE -> {
                    if ("RELOC_MAP".equalsIgnoreCase(line)) {
                        if (codeIndex != length) {
                            throw new LoaderException(
                                "Quantidade de words em CODE (" + codeIndex + ") difere de LENGTH (" + length + ")."
                            );
                        }
                        section = Section.RELOC_MAP;
                        break;
                    }
                    if ("END".equalsIgnoreCase(line)) {
                        throw new LoaderException("Seção RELOC_MAP ausente antes de END (linha " + lineNum + ").");
                    }
                    if (codeIndex >= length) {
                        throw new LoaderException(
                            "Excesso de words na seção CODE na linha " + lineNum + " (LENGTH = " + length + ")."
                        );
                    }
                    if (!line.matches("[0-9A-Fa-f]{6}")) {
                        throw new LoaderException(
                            "Word inválida na seção CODE na linha " + lineNum + " (esperado 6 dígitos hex): " + line
                        );
                    }
                    code[codeIndex++] = Integer.parseInt(line, 16) & 0xFFFFFF;
                }

                case RELOC_MAP -> {
                    if ("END".equalsIgnoreCase(line)) {
                        section = Section.AFTER_END;
                        break;
                    }
                    if (mode == ExecMode.ABSOLUTE) {
                        throw new LoaderException(
                            "RELOC_MAP deve estar vazio em MODE ABSOLUTE (linha " + lineNum + ")."
                        );
                    }

                    String[] parts = line.split("\\s+");
                    if (parts.length != 2) {
                        throw new LoaderException(
                            "Entrada inválida no RELOC_MAP na linha " + lineNum + ": " + line
                        );
                    }

                    int idx = parseHexInt(parts[0], lineNum, "índice do RELOC_MAP");
                    if (idx < 0 || idx >= length) {
                        throw new LoaderException(
                            "Índice do RELOC_MAP fora dos limites do código na linha " + lineNum + ": " + parts[0]
                        );
                    }

                    FieldType fieldType = parseFieldType(parts[1], lineNum);
                    if (fieldType == FieldType.A20 && idx + 1 >= length) {
                        throw new LoaderException(
                            "Entrada A20 truncada no final do código na linha " + lineNum + " (índice " + idx + ")."
                        );
                    }
                    if (relocMap.containsKey(idx)) {
                        throw new LoaderException(
                            "Índice duplicado no RELOC_MAP na linha " + lineNum + ": " + parts[0]
                        );
                    }
                    relocMap.put(idx, fieldType);
                }

                case AFTER_END -> throw new LoaderException(
                    "Conteúdo inesperado após END na linha " + lineNum + ": " + line
                );
            }
        }

        if (section != Section.AFTER_END) {
            throw new LoaderException("Arquivo .exe incompleto: marcador END não encontrado.");
        }

        return new ExecutableImage(mode, loadAddr, entryPoint, length, code, relocMap);
    }

    private static void validateHeaders(ExecMode mode, Integer loadAddr, Integer entryPoint, Integer length) {
        if (mode == null) {
            throw new LoaderException("Cabeçalho obrigatório MODE ausente.");
        }
        if (entryPoint == null) {
            throw new LoaderException("Cabeçalho obrigatório ENTRY_POINT ausente.");
        }
        if (length == null) {
            throw new LoaderException("Cabeçalho obrigatório LENGTH ausente.");
        }
        if (mode == ExecMode.ABSOLUTE && loadAddr == null) {
            throw new LoaderException("Cabeçalho LOAD_ADDR é obrigatório em MODE ABSOLUTE.");
        }
        if (mode == ExecMode.RELOCATABLE && loadAddr != null) {
            throw new LoaderException("Cabeçalho LOAD_ADDR não deve ser informado em MODE RELOCATABLE.");
        }
    }

    private static String stripComment(String line) {
        int commentIdx = line.indexOf(';');
        return (commentIdx >= 0) ? line.substring(0, commentIdx) : line;
    }

    private static ExecMode parseMode(String value, int lineNum) {
        try {
            return ExecMode.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new LoaderException("Modo de execução inválido na linha " + lineNum + ": " + value, ex);
        }
    }

    private static FieldType parseFieldType(String value, int lineNum) {
        try {
            return FieldType.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new LoaderException("Tipo de campo inválido no RELOC_MAP na linha " + lineNum + ": " + value, ex);
        }
    }

    private static int parseHexInt(String hex, int lineNum, String fieldName) {
        if (!hex.matches("[0-9A-Fa-f]{1,6}")) {
            throw new LoaderException(
                "Valor hexadecimal inválido para " + fieldName + " na linha " + lineNum + ": " + hex
            );
        }
        return Integer.parseInt(hex, 16);
    }
}