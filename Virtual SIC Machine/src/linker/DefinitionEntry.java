package linker;

/** Linha D do .obj: símbolo exportado (EXTDEF ou nome do módulo), endereço relativo e modo 'r'/'a'. */
public record DefinitionEntry(String symbol, int relAddr, char mode) {}
