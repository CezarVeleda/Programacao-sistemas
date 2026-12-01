package linker;

/**
 * Uma word de 24 bits de um bloco T.
 * Token "HEX:a"      -> relocatable = false, type = null.
 * Token "HEX:r:TIPO" -> relocatable = true,  type = TIPO.
 */
public record AnnotatedWord(int value, boolean relocatable, FieldType type) {}
