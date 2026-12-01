package linker;

/**
 * Tipo do campo relocável/externo de uma word (contrato compartilhado com a Parte 3).
 *
 * W24: a word inteira (diretiva WORD).
 * A20: endereço de 20 bits do Formato 4, dividido entre word[i] e word[i+1].
 * D12: 12 bits baixos de word[i] (Formato 3 direto, b=0 e p=0).
 */
public enum FieldType { W24, A20, D12 }
