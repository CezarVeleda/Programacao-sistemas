# Relatório "NãoFuncional" — estado da `main` em 09/12/2026

Base analisada: `origin/main` = `4aac40d` ("Inclusão do carregamento de multiplos arquivos na interface").
Todas as branches remotas (`Maquina-e-Montador-Review`, `feature/ligador-pass1`,
`Analisador-Léxico-e-Utilitários-de-String-(ParsedLine)`) **já estão mescladas na `main`**
(`git merge-base --is-ancestor` confirmou as três). As branches `OPTAB`, `feature/symtab` e
`grupo-2-stores` foram apagadas do remoto. Não havia nada a mesclar.

Como foi verificado: clone limpo, `javac` (JDK 27, `--release` padrão) em tudo (`src` + `test`),
execução de todos os testes existentes, e um harness de ponta a ponta
(`.asm` → MacroProcessor → Montador → Ligador P1+P2 → RelocatingLoader → MaquinaSic) com programas
pequenos escritos para provocar cada suspeita. Cada item abaixo foi **reproduzido**, não só lido.

## 1. O que funciona (para não "consertar" o que não está quebrado)

| Item | Resultado |
|---|---|
| Compilação de `src` + `test` | OK, zero erros (o problema do `unused/OpMap.java` sumiu no commit `4f7585c`) |
| Testes existentes | LinkerPass1 38/38, Optab 12/12, Symtab 18/18, DefTab 15/15, NamTab 20/20, ParsedLine 64/64 |
| Ponta a ponta com `MAIN.asm` + `MATH.asm` (exemplo do PDF), carga em `0x10` | OK: `.exe` e `.map` corretos (TSG `MAIN 0, MATH C, SOMA E, DADO_EXT C`, total `0x10`, entrada `5`); relocação W24/A20 aplicada; A = 6; programa termina com L = −1 |
| WORD / BYTE / RESW no `.obj`, `START` ≠ 0 | OK |

Ou seja: **o caminho feliz documentado nos PDFs roda**. O que quebra são os cantos abaixo.

## 2. O que não funciona

Gravidade: **A** = derruba o fluxo / resultado errado em programa comum; **M** = resultado errado em
caso específico; **B** = higiene / risco.

### NF-01 (A) MacroProcessor: `MEND` vaza para o fonte expandido — qualquer macro quebra o pipeline
- **Sintoma:** com qualquer macro, o pipeline para em `Linha 4: Instrução não reconhecida - MEND`.
  Saída do processador para `macro1.asm`: `LDA X1 / ADD X2 / MEND / STA R …`.
- **Causa:** `getLine()` devolve a linha `MEND` ao `process()`, que a grava (não é MACRO nem está na NamTab).
- **Origem:** `72d50e5` (alecalmeida, 12/11) — laço principal e multiplexador.

### NF-02 (A) MacroProcessor: o rótulo da linha de chamada some
- **Sintoma:** `INICIO SOMA2 X1,X2` vira só o corpo; `END INICIO` fica com símbolo indefinido.
- **Causa:** `expand()` só empilha o ponteiro e os argumentos; o label de `callLine` nunca é escrito.
- **Origem:** `72d50e5` / `9184189`.

### NF-03 (M) MacroProcessor: macro definida dentro de macro não funciona na expansão
- **Sintoma:** `EXT MACRO &A` contendo `INNER MACRO &B … MEND` → `IllegalStateException: Fim de arquivo inesperado antes do MEND da macro INNER`.
- **Causa:** durante a expansão, `define()` lê do `BufferedReader` do arquivo em vez da DEFTAB (usa `input.readLine()` direto).
- **Origem:** `72d50e5`. (A definição aninhada em si é armazenada certo pelo `DefTab`, `15f0c6b`.)

### NF-04 (A) MaquinaSic: SHIFTL deixou de ser circular — 4 dos 55 testes do Grupo 4 falham
- **Sintoma:** `0x800000 << 1` dá 0 (devia ser 1); `0xABCDEF << 4` dá `BCDEF0` (devia ser `BCDEFA`).
- **Causa:** `shiftl` usa `(val << n) & 0xFFFFFF` (lógico). Pelo Beck (e pelo enunciado) é rotação circular.
- **Origem:** `1181d71` (JBCplay, 13/11), commit "correcoes no ciclo de execucao…" que reescreveu o arquivo e trocou o `shiftl` sem avisar na mensagem.
- **Evidência:** `TestesGrupo4` (do Cezar) → `51 OK, 4 falhas`. Esse teste **não está no repositório**, por isso ninguém viu.

### NF-05 (A) Imediato de 12 bits: VM lê 2048..4095 como negativo; Montador não valida faixa
- **Sintoma 1:** `LDA #3000` → A = `FFFFFBB8` (−1096). `LDB #5000` → montado como `0388` (904) sem aviso.
- **Sintoma 2 (o mais grave):** `LDB #TAB` com `TAB` em endereço ≥ 2048 (modo direto, quando o PC-relativo não alcança) carrega **endereço negativo**. Num programa carregado acima de `0x800`, `LDB #LABEL` seguido de uso de B quebra com `Endereço ... -1077`.
- **Causa:** `decodeFlags` estende o sinal de 12 bits para todo imediato puro (`isNegativeImmediate`); o Montador aceita qualquer inteiro e trunca com `& 0xFFF`. Imediato/direto de F3 é endereço sem sinal; o commit tratou como número com sinal para fazer `#-5` funcionar.
- **Origem:** VM: `1181d71`; Montador: `698ad29` (JBCplay, 21/10), mantido em `4f7585c`.

### NF-06 (A) GUI "Montar → Compilar → Rodar" perde WORD/BYTE/RESW
- **Sintoma:** `LDA VAL / ADD VAL2 / STA RES / RSUB` com dados depois: A = 0 (devia ser 42). A saída "plana" só tem as 4 instruções; os dados não estão na memória.
- **Prova com o próprio material do grupo:** `src/assembler/test-material/mont-test.txt` (cujo comentário diz "A = 99") **nunca termina** na `main`: A = `01000A`, PC = 2007, `executionEnded = false`. O `mont-test-result.txt` "passava" porque também só tinha instruções.
- **Causa:** `segundaPassagem` só faz `codigoObjeto += texto` para instruções; `emitirWord/emitirByte/RESW/RESB` só alimentam o `.obj`.
- **Origem:** `698ad29`; a Parte 1 (`4f7585c`) consertou o `.obj` mas não a saída plana usada pela GUI.
- Só o caminho "Ligar e Carregar módulos" (que usa o `.obj`) estava correto para dados.

### NF-07 (M) `SHIFTL A,4` / `SHIFTR A,4` não montam
- **Sintoma:** `Linha 3: Registrador inválido: 4`.
- **Causa:** `gerarCodigoObjeto` trata o 2º operando de **toda** instrução F2 como registrador. Em SHIFTL/SHIFTR é `n` (1..16, codificado `n−1`).
- **Origem:** `698ad29`.

### NF-08 (M) EQU / ORG / CSECT / LTORG / USE aceitos e ignorados em silêncio; EQU define o valor errado
- **Sintoma:** `TAM EQU 5` + `LDA #TAM` → A = `0x10` (o endereço de `TAM`, não 5). `ORG 10` não faz nada.
- **Causa:** o `LexicalAnalyzer` reconhece as palavras (`DIRECTIVES`) mas o `Dirtab` não tem handler; `executar()` devolve `false` e o `Montador` ignora o retorno. O rótulo é definido com LOCCTR antes.
- **Origem:** `7907b4a` (Dirtab) + `0a3e350` (lexer) + `698ad29`.

### NF-09 (B) `BASE LABEL` ignorado
- **Sintoma:** só `BASE <número>` funciona; com rótulo o modo base-relativo nunca é usado.
- **Causa:** `handle_BASE` só faz `Integer.valueOf`; o `catch` diz "resolvidos na 2ª passagem" mas ninguém resolve.
- **Impacto:** baixo (endereço direto de 12 bits cobre a memória de 4095 words), mas o comentário promete algo que não existe.

### NF-10 (A) MaquinaSic: não se protege de programas errados
- **Sintoma 1:** `+LDA 5000` → `ArrayIndexOutOfBoundsException: Index 15000 out of bounds for length 12285` sai do `step()` (na GUI, derruba o handler do botão).
- **Sintoma 2:** opcode desconhecido vira NOP em silêncio (`compute` sem `default`).
- **Sintoma 3:** `run()` sem limite: `INICIO J INICIO` trava a janela (executa na EDT) para sempre.
- **Origem:** `1181d71` e anteriores (`Organização Interna da Maquina`, `86d6268`).

### NF-11 (B) `tix` (Grupo 3) compara antes de truncar a 24 bits
- **Sintoma:** com X = `0x7FFFFF`, o `+1` vira `+8388608` no `int` Java, mas o registrador guarda −8388608; o CC sai errado.
- **Origem:** Grupo 3. É o mesmo bug que o Cezar achou e corrigiu no `TIXR`.

### NF-12 (B) Higiene do repositório e cobertura de testes
- **17 arquivos `.class`** versionados em `src/assembler/` (`4f7585c`, JuanItu). O `.gitignore` só cobre `build/` e `dist/`.
- `ParsedLineTest.java` está em `src/` (`78755be`), fora de `test/`.
- `PipelineRunner` ainda tem o comentário "descomente quando o pacote linker estiver completo" sobre código que já está descomentado.
- **Nenhum teste** para: MacroProcessor, Montador, VM (o `TestesGrupo4` está só na pasta do Cezar, com `import VirtualMachine…` antigo), Loader e Pipeline.
- `build.xml`/NetBeans: **não verificado** (não há `ant` instalado nesta máquina). O build manual com `javac` funciona.

## 3. Resumo por autor/commit (para o vídeo, sem apontar dedo)

| Commit | Autor | Itens |
|---|---|---|
| `72d50e5` Multiplexador de Leitura/Escrita | alecalmeida | NF-01, NF-02, NF-03 |
| `1181d71` Correções no ciclo de execução | JBCplay | NF-04, NF-05 (VM), NF-10 |
| `698ad29` Montador, testes e ajustes | JBCplay | NF-05 (Montador), NF-06, NF-07, NF-08 |
| `7907b4a` / `0a3e350` Dirtab / Léxico | grupo | NF-08, NF-09 |
| `4f7585c` Parte 1 | JuanItu | NF-06 (não corrigiu a saída plana), NF-12 (`.class`) |
| `5c17d96` / `f453a4c` / `15f0c6b` | grupo | contexto do NF-03 |
| Grupo 3 (`tix`) | grupo | NF-11 |

A Parte 2 do Cezar (`a03f03e`, `9a76151`) **não** aparece em nenhum defeito: 38/38 testes e o ponta a ponta confere.
