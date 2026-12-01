package linker;

public final class WordBitUtils {

    private WordBitUtils() {
    }

    /**
     * Aplica (+delta) ou (-delta) no campo especificado em buffer[idx].
     * Para A20 (Formato 4), altera o par (buffer[idx], buffer[idx + 1]).
     */
    public static void applyDelta(int[] buffer, int idx, FieldType type, int delta, char sign) {
        if (buffer == null) {
            throw new IllegalArgumentException("Buffer de palavras não pode ser nulo.");
        }
        if (idx < 0 || idx >= buffer.length) {
            throw new IndexOutOfBoundsException("Índice fora dos limites do buffer: " + idx);
        }
        if (sign != '+' && sign != '-') {
            throw new IllegalArgumentException("Sinal de relocação inválido: " + sign);
        }

        int signedDelta = (sign == '+') ? delta : -delta;

        switch (type) {
            case W24 -> {
                buffer[idx] = (buffer[idx] + signedDelta) & 0xFFFFFF;
            }
            case D12 -> {
                int upper = buffer[idx] & 0xFFF000;
                int disp12 = (buffer[idx] + signedDelta) & 0x000FFF;
                buffer[idx] = upper | disp12;
            }
            case A20 -> {
                if (idx + 1 >= buffer.length) {
                    throw new IllegalArgumentException("Formato 4 truncado no índice " + idx);
                }
                int w1 = buffer[idx];
                int w2 = buffer[idx + 1];
                int addr20 = ((w1 & 0x000FFF) << 8) | ((w2 >> 16) & 0xFF);
                int newAddr20 = (addr20 + signedDelta) & 0xFFFFF;
                buffer[idx] = (w1 & 0xFFF000) | ((newAddr20 >> 8) & 0x000FFF);
                buffer[idx + 1] = ((newAddr20 & 0xFF) << 16) | (w2 & 0x00FFFF);
            }
        }
    }

    public static String toHex24(int word) {
        return String.format("%06X", word & 0xFFFFFF);
    }
}