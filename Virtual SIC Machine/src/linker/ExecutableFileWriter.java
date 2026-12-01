package linker;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public class ExecutableFileWriter {

    public String format(ExecutableImage image) {
        if (image == null) {
            throw new IllegalArgumentException("ExecutableImage não pode ser nula.");
        }

        StringBuilder sb = new StringBuilder();
        sb.append("MODE ").append(image.mode().name()).append(System.lineSeparator());

        if (image.mode() == ExecMode.ABSOLUTE) {
            if (image.loadAddr() == null) {
                throw new IllegalArgumentException("LOAD_ADDR é obrigatório para modo ABSOLUTE.");
            }
            sb.append("LOAD_ADDR ").append(WordBitUtils.toHex24(image.loadAddr())).append(System.lineSeparator());
        }

        sb.append("ENTRY_POINT ").append(WordBitUtils.toHex24(image.entryPoint())).append(System.lineSeparator());
        sb.append("LENGTH ").append(WordBitUtils.toHex24(image.length())).append(System.lineSeparator());

        sb.append("CODE").append(System.lineSeparator());
        for (int word : image.code()) {
            sb.append(WordBitUtils.toHex24(word)).append(System.lineSeparator());
        }

        sb.append("RELOC_MAP").append(System.lineSeparator());
        if (image.relocMap() != null) {
            for (Map.Entry<Integer, FieldType> entry : image.relocMap().entrySet()) {
                sb.append(WordBitUtils.toHex24(entry.getKey()))
                  .append(" ")
                  .append(entry.getValue().name())
                  .append(System.lineSeparator());
            }
        }

        sb.append("END").append(System.lineSeparator());
        return sb.toString();
    }

    public void write(ExecutableImage image, Path outputPath) throws IOException {
        String content = format(image);
        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            writer.write(content);
        }
    }
}