package linker;

/** Módulo e a posição (em words) onde seu segmento começa no programa ligado. */
public record ModuleWithOffset(ObjectModule module, int segmentOffset) {}
