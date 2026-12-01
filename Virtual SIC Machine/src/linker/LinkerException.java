package linker;

/** Erro de ligação: .obj malformado, símbolo global duplicado, entrada ambígua etc. */
public class LinkerException extends RuntimeException {
    public LinkerException(String message) { super(message); }
}
