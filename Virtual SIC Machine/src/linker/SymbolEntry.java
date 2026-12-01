package linker;

/** Entrada da TSG: endereço já somado ao offset do segmento (se 'r') e o modo. */
public record SymbolEntry(int relAddr, char mode) {}
