package linker;

import java.util.Map;

public record ExecutableImage(
    ExecMode mode,
    Integer loadAddr,
    int entryPoint,
    int length,
    int[] code,
    Map<Integer, FieldType> relocMap
) {}