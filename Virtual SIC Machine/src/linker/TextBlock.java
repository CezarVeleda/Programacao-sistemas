package linker;

import java.util.List;

/** Linha T do .obj: words contíguas a partir de startRelAddr. */
public record TextBlock(int startRelAddr, List<AnnotatedWord> words) {
    public TextBlock {
        words = List.copyOf(words);
    }
}
