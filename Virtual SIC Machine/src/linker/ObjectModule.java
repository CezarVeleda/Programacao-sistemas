package linker;

import java.util.List;

/** Um arquivo .obj já lido e validado. entryPointRel é null quando o registro E vem sem endereço. */
public record ObjectModule(
        String name,
        int startAddr,
        int length,
        List<DefinitionEntry> definitions,
        List<UseEntry> uses,
        List<TextBlock> textBlocks,
        Integer entryPointRel
) {
    public ObjectModule {
        definitions = List.copyOf(definitions);
        uses = List.copyOf(uses);
        textBlocks = List.copyOf(textBlocks);
    }
}
