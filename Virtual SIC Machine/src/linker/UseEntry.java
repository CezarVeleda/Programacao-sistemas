package linker;

/** Linha U do .obj: uso de símbolo externo na word relAddr, com o tipo do campo e o sinal (+/-). */
public record UseEntry(String symbol, int relAddr, FieldType type, char sign) {}
