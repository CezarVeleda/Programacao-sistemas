package assembler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Montador {

    private final Optab optab;
    private final Dirtab dirtab;
    private final AddressingResolver resolver;
    private final Symtab symtab;
    private final Dirtab.EstadoMontador estado;
    private final ObjectModule modulo;

    /** Saída "plana" (só instruções) usada pela GUI/VM. Não mudou. */
    private String codigoObjeto = "";
    /** Saída relocável (.obj) com H/D/U/T/E. */
    private String arquivoObjeto = "";

    /** Reconhecidas pelo analisador léxico, mas sem implementação: falham em vez de serem ignoradas. */
    private static final Set<String> DIRETIVAS_NAO_SUPORTADAS = Set.of("ORG", "CSECT", "LTORG", "USE");

    private int numeroLinha;

    public Montador() {
        this.optab = new Optab();
        this.dirtab = new Dirtab();
        this.resolver = new AddressingResolver();
        this.symtab = new Symtab();
        this.estado = new Dirtab.EstadoMontador();
        this.modulo = new ObjectModule();
    }

    public void montar(String linhasFonte) {
        reset();
        symtab.reset();
        estado.reset();
        primeiraPassagem(linhasFonte);
        validarReferenciasExternas();
        segundaPassagem(linhasFonte);
        arquivoObjeto = modulo.render();
    }

    private void reset() {
        codigoObjeto = "";
        arquivoObjeto = "";
        modulo.reset();
    }

    private static String[] dividirLinhas(String fonte) {
        return fonte.split("\\R", -1);
    }

    /** Exceção com o número da linha do fonte (quando houver). */
    private RuntimeException erro(String mensagem) {
        return new RuntimeException(numeroLinha > 0 ? "Linha " + numeroLinha + ": " + mensagem : mensagem);
    }

    // ------------------------------------------------------------------ Passagem 1

    private void primeiraPassagem(String linhasFonte) {
        estado.locctr = 0;
        estado.baseRegisterValue = null;
        estado.isFinished = false;
        numeroLinha = 0;

        for (String linha : dividirLinhas(linhasFonte)) {
            numeroLinha++;
            ParsedLine token = LexicalAnalyzer.parseLine(linha);
            if (token == null) {
                continue;
            }

            boolean temRotulo = token.label() != null && !token.label().isEmpty();
            String op = token.operation() == null ? "" : token.operation().toUpperCase(Locale.ROOT);

            // START: o rótulo é o nome do módulo (CSNAME). É cadastrado uma única vez,
            // já com o endereço inicial correto.
            if (token.isDirective() && op.equals("START")) {
                dirtab.executar(token.operation(), estado, token.label(), token.operand());
                if (temRotulo) {
                    symtab.define(token.label(), estado.startAddress, SymbolType.RELATIVE);
                }
                continue;
            }

            if (token.isDirective() && DIRETIVAS_NAO_SUPORTADAS.contains(op)) {
                throw erro("Diretiva não suportada: " + op);
            }

            if (token.isDirective() && op.equals("EQU")) {
                definirEqu(token);
                continue;
            }

            if (temRotulo) {
                symtab.define(token.label(), estado.locctr, SymbolType.RELATIVE);
            }

            if (token.isDirective()) {
                dirtab.executar(token.operation(), estado, token.label(), token.operand());
                if (estado.isFinished) {
                    break; // END: nada depois dele faz parte do módulo
                }
            } else {
                Optional<InstructionData> instOpt = optab.get(token.operation());
                if (instOpt.isPresent()) {
                    InstructionData inst = instOpt.get();
                    int avanco = inst.tamanhoPalavras() + (token.e() ? 1 : 0);
                    estado.locctr += avanco;
                } else {
                    throw erro("Instrução não reconhecida - " + token.operation());
                }
            }
        }

        // CSLTH (também calculado no END; aqui cobre programas sem END)
        estado.csLength = estado.locctr - estado.startAddress;
    }

    private static final Pattern EXPRESSAO_EQU =
            Pattern.compile("^(\\*|\\d+|[A-Za-z_$][A-Za-z0-9_$]*)([+-]\\d+)?$");

    /**
     * EQU valor | * | SIMBOLO [+/- N]. O símbolo usado precisa estar definido antes do EQU.
     * Número gera símbolo absoluto; '*' e símbolos relativos geram símbolo relativo.
     */
    private void definirEqu(ParsedLine token) {
        if (token.label() == null || token.label().isEmpty()) {
            throw erro("EQU exige um rótulo");
        }
        String operando = token.operand() == null ? "" : token.operand().replaceAll("\\s+", "");
        Matcher m = EXPRESSAO_EQU.matcher(operando);
        if (!m.matches()) {
            throw erro("Operando de EQU inválido: " + token.operand());
        }

        String termo = m.group(1);
        int deslocamento = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        int valor;
        SymbolType tipo;
        if (termo.equals("*")) {
            valor = estado.locctr;
            tipo = SymbolType.RELATIVE;
        } else if (Character.isDigit(termo.charAt(0))) {
            valor = Integer.parseInt(termo);
            tipo = SymbolType.ABSOLUTE;
        } else {
            Optional<SymbolData> ref = symtab.lookup(termo);
            if (ref.isEmpty()) {
                throw erro("EQU: o símbolo '" + termo + "' precisa estar definido antes do EQU");
            }
            valor = ref.get().endereco();
            tipo = ref.get().tipo();
        }
        valor += deslocamento;
        if (valor < 0) {
            throw erro("EQU resultou em valor negativo (" + valor + ")");
        }
        symtab.define(token.label(), valor, tipo);
    }

    /** Um símbolo não pode ser ao mesmo tempo EXTREF e definido neste módulo. */
    private void validarReferenciasExternas() {
        numeroLinha = 0;
        for (String ref : estado.extRefs) {
            if (symtab.contains(ref)) {
                throw erro("O símbolo '" + ref + "' está em EXTREF mas também é definido neste módulo");
            }
        }
    }

    // ------------------------------------------------------------------ Passagem 2

    private void segundaPassagem(String linhasFonte) {
        int startAddress = estado.startAddress;
        estado.locctr = startAddress;
        estado.baseRegisterValue = null;
        estado.isFinished = false;
        numeroLinha = 0;

        String nomeModulo = estado.programName.isBlank() ? "NONAME" : estado.programName;
        modulo.header(nomeModulo, startAddress, estado.csLength);
        modulo.addDefinition(nomeModulo, startAddress, true); // D <CSNAME> 000000 r

        for (String linha : dividirLinhas(linhasFonte)) {
            numeroLinha++;
            ParsedLine token = LexicalAnalyzer.parseLine(linha);
            if (token == null) {
                continue;
            }

            if (token.isDirective()) {
                processarDiretiva(token);
                if (estado.isFinished) {
                    break;
                }
                continue;
            }

            Optional<InstructionData> instOpt = optab.get(token.operation());
            if (instOpt.isEmpty()) {
                continue;
            }

            InstructionData inst = instOpt.get();
            AddressingResult result = null;

            // Modo de relocação da 1ª word da instrução (a 2ª word do formato 4 é sempre 'a')
            String modoPrimeira = "a";

            if (inst.formato() != 2) {
                String operando = token.operand();

                if (operando == null || operando.isEmpty()) {
                    // Instruções sem operando (RSUB) recebem deslocamento 0 puro
                    result = new AddressingResult(0, false, false, token.e());

                } else if (token.i() && !token.n() && ehNumero(operando)) {
                    // Imediato numérico (#5): p=0 e b=0, valor absoluto
                    int valorImediato = Integer.parseInt(operando);
                    verificarImediato(valorImediato, token.e());
                    result = new AddressingResult(valorImediato, false, false, token.e());

                } else if (ehNumero(operando)) {
                    result = resolver.resolveAddressing(
                            Integer.parseInt(operando), estado.locctr, estado.baseRegisterValue, token.e());

                } else {
                    Optional<SymbolData> symOpt = symtab.lookup(operando);

                    if (symOpt.isPresent() && symOpt.get().tipo() == SymbolType.ABSOLUTE) {
                        // Símbolo absoluto (EQU numérico): nunca é PC-relativo, não muda com a relocação
                        result = resolverAbsoluto(symOpt.get().endereco(), token);

                    } else if (symOpt.isPresent()) {
                        // Símbolo local
                        result = resolver.resolveAddressing(
                                symOpt.get().endereco(), estado.locctr, estado.baseRegisterValue, token.e());

                        if (symOpt.get().tipo() == SymbolType.RELATIVE) {
                            if (result.isE()) {
                                modoPrimeira = "r:A20";          // formato 4 local
                            } else if (!result.isP() && !result.isB()) {
                                modoPrimeira = "r:D12";          // formato 3 direto local
                            }
                            // PC-relativo e base-relativo: diferença entre endereços do mesmo
                            // módulo, não muda com a relocação -> 'a'
                        }

                    } else if (estado.extRefs.contains(operando)) {
                        // Símbolo externo: endereço 0 no .obj + entrada na Tabela de Uso.
                        // Nunca PC-relativo: ou formato 4 (A20) ou formato 3 direto b=0,p=0 (D12).
                        result = new AddressingResult(0, false, false, token.e());
                        modulo.addUse(operando, estado.locctr, token.e() ? "A20" : "D12", '+');

                    } else {
                        throw erro("Símbolo indefinido: " + operando
                                + " (não está na Symtab nem em EXTREF)");
                    }
                }
            }

            String texto = gerarCodigoObjeto(inst, token, result);
            codigoObjeto += texto + "\n";

            // O formato 4 devolve duas words separadas por espaço: "4B1000 000000"
            List<ObjectModule.Word> words = new ArrayList<>();
            String[] partes = texto.split(" ");
            for (int k = 0; k < partes.length; k++) {
                words.add(new ObjectModule.Word(partes[k], k == 0 ? modoPrimeira : "a"));
            }
            modulo.addWords(estado.locctr, words);

            int avanco = inst.tamanhoPalavras() + (token.e() ? 1 : 0);
            estado.locctr += avanco;
        }
    }

    /** Diretivas na passagem 2: emitem D/T/E quando necessário e então avançam o LOCCTR. */
    private void processarDiretiva(ParsedLine token) {
        String op = token.operation().toUpperCase(Locale.ROOT);

        switch (op) {
            case "EXTDEF" -> {
                for (String nome : Dirtab.dividirLista(token.operand())) {
                    Optional<SymbolData> sym = symtab.lookup(nome);
                    if (sym.isEmpty()) {
                        throw erro("EXTDEF: o símbolo '" + nome + "' não está definido neste módulo");
                    }
                    modulo.addDefinition(nome, sym.get().endereco(),
                            sym.get().tipo() == SymbolType.RELATIVE);
                }
            }
            case "WORD" -> emitirWord(token.operand());
            case "BYTE" -> emitirByte(token.operand());
            case "RESW", "RESB" -> {
                modulo.closeTextRecord(); // encerra T, sem words zeradas
                // Na saída plana (GUI/VM) a memória precisa existir: words zeradas
                int quantidade = Integer.parseInt(token.operand().trim());
                int palavras = op.equals("RESW") ? quantidade : (int) Math.ceil(quantidade / 3.0);
                for (int k = 0; k < palavras; k++) {
                    codigoObjeto += "000000\n";
                }
            }
            case "EQU" -> { } // já resolvido na passagem 1
            case "END" -> {
                String entry = token.operand() == null ? "" : token.operand().trim();
                if (!entry.isEmpty()) {
                    Optional<SymbolData> sym = symtab.lookup(entry);
                    if (sym.isEmpty()) {
                        throw erro("END: o ponto de entrada '" + entry + "' não está definido neste módulo"
                                + (estado.extRefs.contains(entry) ? " (é um símbolo externo)" : ""));
                    }
                    modulo.end(sym.get().endereco());
                } else {
                    modulo.end(null);
                }
            }
            default -> {
                // START, EXTREF, BASE, NOBASE: só atualizam o estado
            }
        }

        dirtab.executar(token.operation(), estado, token.label(), token.operand());

        if (op.equals("BASE")) {
            resolverBaseComRotulo(token.operand());
        }
    }

    /** BASE LABEL: o Dirtab só entende número; o rótulo é resolvido aqui, com a Symtab pronta. */
    private void resolverBaseComRotulo(String operando) {
        String nome = operando == null ? "" : operando.trim();
        if (nome.isEmpty() || ehNumero(nome)) {
            return;
        }
        Optional<SymbolData> sym = symtab.lookup(nome);
        if (sym.isEmpty()) {
            throw erro("BASE: o símbolo '" + nome + "' não está definido neste módulo");
        }
        estado.baseRegisterValue = sym.get().endereco();
    }

    /**
     * Imediato do formato 3: 12 bits SEM sinal (0..4095), pois a VM o trata como endereço/valor
     * direto. Negativos e valores maiores exigem o formato 4 (20 bits com sinal).
     */
    private void verificarImediato(int valor, boolean formato4) {
        int min = formato4 ? -(1 << 19) : 0;
        int max = formato4 ? (1 << 19) - 1 : 4095;
        if (valor < min || valor > max) {
            throw erro("Imediato " + valor + " fora da faixa [" + min + ".." + max + "] do formato "
                    + (formato4 ? "4" : "3; use o formato 4 (+)"));
        }
    }

    private AddressingResult resolverAbsoluto(int valor, ParsedLine token) {
        if (token.i() && !token.n()) {
            verificarImediato(valor, token.e());
            return new AddressingResult(valor, false, false, token.e());
        }
        if (token.e()) {
            return new AddressingResult(valor & 0xFFFFF, false, false, true);
        }
        if (valor > 4095) {
            throw erro("Símbolo absoluto " + valor + " fora do alcance de 12 bits; use o formato 4 (+)");
        }
        return new AddressingResult(valor, false, false, false);
    }

    // ------------------------------------------------------------------ WORD / BYTE

    /**
     * WORD com expressão de somas/subtrações de números, símbolos locais e símbolos EXTREF.
     * Símbolo externo não soma nada ao valor: gera U SIMB LOCCTR W24 sinal.
     */
    private void emitirWord(String operando) {
        if (operando == null || operando.isBlank()) {
            throw erro("WORD exige um operando");
        }
        String expr = operando.replaceAll("\\s+", "");

        long valor = 0;
        int relocLocal = 0;
        List<String> externos = new ArrayList<>();
        List<Character> sinaisExternos = new ArrayList<>();

        int pos = 0;
        while (pos < expr.length()) {
            char sinal = '+';
            char c = expr.charAt(pos);
            if (c == '+' || c == '-') {
                sinal = c;
                pos++;
            } else if (pos != 0) {
                throw erro("Expressão inválida em WORD: " + operando);
            }

            int ini = pos;
            while (pos < expr.length() && ehCaractereDeTermo(expr.charAt(pos))) {
                pos++;
            }
            if (ini == pos) {
                throw erro("Expressão inválida em WORD: " + operando);
            }
            String termo = expr.substring(ini, pos);
            int fator = (sinal == '+') ? 1 : -1;

            if (Character.isDigit(termo.charAt(0))) {
                try {
                    valor += fator * Long.parseLong(termo);
                } catch (NumberFormatException ex) {
                    throw erro("Número inválido em WORD: " + termo);
                }
            } else {
                Optional<SymbolData> sym = symtab.lookup(termo);
                if (sym.isPresent()) {
                    valor += (long) fator * sym.get().endereco();
                    if (sym.get().tipo() == SymbolType.RELATIVE) {
                        relocLocal += fator;
                    }
                } else if (estado.extRefs.contains(termo)) {
                    externos.add(termo);
                    sinaisExternos.add(sinal);
                } else {
                    throw erro("Símbolo indefinido: " + termo + " (não está na Symtab nem em EXTREF)");
                }
            }
        }

        String modo;
        if (relocLocal == 0) {
            modo = "a";
        } else if (relocLocal == 1) {
            modo = "r:W24";
        } else {
            throw erro("Expressão WORD com relocação inválida (" + operando + "): "
                    + "símbolos locais relativos precisam resultar em 0 (absoluta) ou +1 (relocável)");
        }

        for (int k = 0; k < externos.size(); k++) {
            modulo.addUse(externos.get(k), estado.locctr, "W24", sinaisExternos.get(k));
        }
        modulo.addWords(estado.locctr,
                List.of(new ObjectModule.Word(ObjectModule.hex6((int) valor), modo)));
        codigoObjeto += ObjectModule.hex6((int) valor) + "\n";
    }

    /**
     * BYTE C'...' / X'..': empacota os bytes em words de 3 bytes (completando com 00),
     * no mesmo tamanho que Dirtab.handle_BYTE reserva.
     */
    private void emitirByte(String operando) {
        if (operando == null || operando.isBlank()) {
            throw erro("BYTE exige um operando");
        }
        String op = operando.trim();
        List<Integer> bytes = new ArrayList<>();

        if (op.startsWith("C'") && op.endsWith("'") && op.length() >= 3) {
            for (char ch : op.substring(2, op.length() - 1).toCharArray()) {
                bytes.add(ch & 0xFF);
            }
        } else if (op.startsWith("X'") && op.endsWith("'") && op.length() >= 3) {
            String hex = op.substring(2, op.length() - 1);
            if (hex.length() % 2 != 0) {
                hex = "0" + hex;
            }
            try {
                for (int k = 0; k < hex.length(); k += 2) {
                    bytes.add(Integer.parseInt(hex.substring(k, k + 2), 16));
                }
            } catch (NumberFormatException ex) {
                throw erro("BYTE hexadecimal inválido: " + op);
            }
        } else if (ehNumero(op)) {
            bytes.add(Integer.parseInt(op) & 0xFF);
        } else {
            throw erro("Operando de BYTE inválido: " + op);
        }

        List<ObjectModule.Word> words = new ArrayList<>();
        for (int k = 0; k < bytes.size(); k += 3) {
            int b0 = bytes.get(k);
            int b1 = k + 1 < bytes.size() ? bytes.get(k + 1) : 0;
            int b2 = k + 2 < bytes.size() ? bytes.get(k + 2) : 0;
            words.add(new ObjectModule.Word(String.format("%02X%02X%02X", b0, b1, b2), "a"));
            codigoObjeto += String.format("%02X%02X%02X", b0, b1, b2) + "\n";
        }
        modulo.addWords(estado.locctr, words);
    }

    private static boolean ehCaractereDeTermo(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    // ------------------------------------------------------------------ Código objeto

    private String gerarCodigoObjeto(InstructionData inst, ParsedLine token, AddressingResult result) {
        if (inst.formato() == 2) {
            int r1 = 0;
            int r2 = 0;
            boolean ehShift = inst.opcode() == 0xA4 || inst.opcode() == 0xA8; // SHIFTL / SHIFTR
            if (token.operand() != null && !token.operand().isEmpty()) {
                String[] regs = token.operand().split(",");
                r1 = getRegisterNumber(regs[0]);
                if (regs.length > 1) {
                    r2 = ehShift ? getShiftCount(regs[1]) : getRegisterNumber(regs[1]);
                }
            }
            // Adiciona o preenchimento "00" no final para ocupar a palavra inteira (6 hexadecimais)
            return String.format("%02X%X%X00", inst.opcode(), r1, r2);
        }

        int opcodeBase = inst.opcode() & 0xFC;
        int nFlag = token.n() ? 2 : 0;
        int iFlag = token.i() ? 1 : 0;
        int primeiroByte = opcodeBase | nFlag | iFlag;

        int xFlag = token.x() ? 0x80 : 0;
        int bFlag = result.isB() ? 0x40 : 0;
        int pFlag = result.isP() ? 0x20 : 0;
        int eFlag = result.isE() ? 0x10 : 0;

        int disp = result.getDisp();

        if (token.e()) {
            int segundoByte = xFlag | bFlag | pFlag | eFlag | ((disp >> 16) & 0x0F);
            int terceiroByte = (disp >> 8) & 0xFF;
            int quartoByte = disp & 0xFF;
            return String.format("%02X%02X%02X %02X0000", primeiroByte, segundoByte, terceiroByte, quartoByte);
        } else {
            int segundoByte = xFlag | bFlag | pFlag | eFlag | ((disp >> 8) & 0x0F);
            int terceiroByte = disp & 0xFF;
            return String.format("%02X%02X%02X", primeiroByte, segundoByte, terceiroByte);
        }
    }

    /** SHIFTL/SHIFTR r1,n: n vai de 1 a 16 e é gravado como n-1 (convenção do Beck). */
    private int getShiftCount(String texto) {
        int n;
        try {
            n = Integer.parseInt(texto.trim());
        } catch (NumberFormatException e) {
            throw erro("Quantidade de deslocamento inválida: " + texto.trim());
        }
        if (n < 1 || n > 16) {
            throw erro("Quantidade de deslocamento fora de 1..16: " + n);
        }
        return n - 1;
    }

    private int getRegisterNumber(String reg) {
        if (reg == null || reg.trim().isEmpty()) {
            return 0;
        }
        return switch (reg.trim().toUpperCase()) {
            case "A" ->
                0;
            case "X" ->
                1;
            case "L" ->
                2;
            case "B" ->
                3;
            case "S" ->
                4;
            case "T" ->
                5;
            case "F" ->
                6;
            case "PC" ->
                8;
            case "SW" ->
                9;
            default ->
                throw erro("Registrador inválido: " + reg.trim());
        };
    }

    private boolean ehNumero(String str) {
        try {
            Integer.parseInt(str);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ Saídas

    /** Saída plana (só instruções), como antes — usada pela GUI/VM. */
    public String getCodigoObjeto() {
        return codigoObjeto;
    }

    /** Conteúdo do arquivo objeto relocável (.obj): H, D, U, T, E. */
    public String getArquivoObjeto() {
        return arquivoObjeto;
    }

    /** Grava o .obj em disco (UTF-8). */
    public void salvarArquivoObjeto(Path destino) throws IOException {
        Files.write(destino, arquivoObjeto.getBytes(StandardCharsets.UTF_8));
    }
}