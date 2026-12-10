# Programação de Sistemas — Cadeia SIC/XE

Implementação, em Java, de uma cadeia completa de software básico para o computador hipotético
**SIC/XE** (L. Beck, *System Software*), com a alteração do professor de **endereçamento por palavra**
(1 word = 24 bits = 3 bytes; memória de 4095 words).

```
 .asm ──► Processador de Macros ──► Montador ──► .obj ──► Ligador (P1 + P2) ──► .map / .exe
                                                                                    │
                                                         Máquina virtual  ◄── Carregador relocador
```

| Etapa | O que faz | Pacote |
|---|---|---|
| Máquina virtual | Executa instruções SIC/XE (formatos 2, 3 e 4), com interface gráfica | `virtualmachine`, `gui` |
| Montador | 2 passagens; gera código objeto **relocável** (`.obj`) com símbolos externos | `assembler` |
| Processador de macros | 1 passagem; macros com parâmetros, chamadas e definições aninhadas | `macroprocessor` |
| Ligador, passagem 1 | Lê os `.obj`, posiciona os módulos e monta a tabela de símbolos globais (`.map`) | `linker` |
| Ligador, passagem 2 | Aplica relocação e resolve símbolos externos; gera o `.exe` | `linker` |
| Carregador | Lê o `.exe`, relocaliza para o endereço escolhido e carrega na máquina | `loader` |
| Integração | Encadeia tudo (`PipelineRunner`) | `main` |

## Requisitos

- **JDK 21 ou superior** (testado com JDK 27). Nada além do JDK: não há dependências externas.
- Para o projeto NetBeans, abra a pasta `Virtual SIC Machine/` (`main.Main` é a classe principal).

## Compilar e abrir a interface

Todos os comandos abaixo partem da pasta `Virtual SIC Machine/`:

```bash
cd "Virtual SIC Machine"
mkdir -p out
javac -encoding UTF-8 -d out $(find src -name "*.java")
java -cp out main.Main
```

A janela **"Maquina virtual: SIC/XE"** abre com os menus Arquivo, Compilar, Montar, Maquina, Opções e Sair.

## Usando a interface

Há três caminhos. Os menus são habilitados conforme o estado (por exemplo, "Maquina" só depois de
carregar um programa).

### A) Programa de módulo único (Arquivo → Carregar arquivo)

1. **Arquivo → Carregar arquivo**: escolha um `.txt` com o fonte assembly.
2. **Montar → Montar código**: o código de máquina aparece no editor (uma word hexadecimal de 6 dígitos por linha; instruções do formato 4 ocupam duas words).
3. **Compilar → Compilar código de máquina**: grava as words na memória a partir do endereço 0.
4. **Maquina → Rodar** (executa até o fim) ou **Passo** (uma instrução por vez). **Reiniciar** zera registradores e memória.

Este caminho **não** usa o processador de macros nem o ligador: símbolos externos (`EXTREF`) ficam com endereço 0.

### B) Vários módulos (Arquivo → Ligar e Carregar módulos)

É o caminho completo da cadeia: macros → montador → ligador → carregador.

1. **Arquivo → Ligar e Carregar módulos (.asm)**.
2. Selecione **um ou mais** arquivos `.asm` ou `.txt` (a ordem dos arquivos devolvida pela janela de seleção é a ordem de ligação; o módulo com `END <rótulo>` fornece o ponto de entrada).
3. Informe o **endereço de carga (PROGADDR)** em hexadecimal, entre `0000` e `0FFE` (padrão `0100`).
4. Uma caixa de diálogo mostra o mapa, o executável e o `LoadResult`. Os arquivos gerados ficam na pasta **`saida_gui/`**, ao lado do primeiro arquivo escolhido:
   `<módulo>.obj`, `PROGRAMA.map` e `PROGRAMA.exe`.
5. Use **Maquina → Rodar / Passo** para executar e observe registradores e memória.

### C) Carregar um executável pronto (Arquivo → Carregar executável)

**Arquivo → Carregar executável (.exe)**, escolha o `.exe` e o PROGADDR. Como o `.exe` é relocável, o mesmo
arquivo pode ser carregado em endereços diferentes sem religar.

Os temas de cores ficam em **Opções → Temas**.

## Usando pela linha de comando

**Só o montador** (gera `MAIN.obj` e `MATH.obj` ao lado de cada `.asm`):

```bash
java -cp out assembler.MontadorCli test/assembler/MAIN.asm test/assembler/MATH.asm
```

**Cadeia completa a partir de código Java** (o que a interface faz por baixo):

```java
MaquinaSic vm = new MaquinaSic();
PipelineRunner.PipelineResult r = new PipelineRunner().runPipeline(
        List.of(Path.of("MAIN.asm"), Path.of("MATH.asm")),  // módulos, na ordem de ligação
        0x100,                                              // PROGADDR
        Path.of("saida"),                                   // recebe .obj, PROGRAMA.map, PROGRAMA.exe
        vm);
vm.run();
System.out.println(vm.getMachineStateSnapshot().A);         // registrador A ao final
```

## Exemplo completo: MAIN + MATH

`test/assembler/MAIN.asm` chama a sub-rotina `SOMA` e usa o dado `DADO_EXT`, ambos definidos em
`test/assembler/MATH.asm`. Carregando os dois pela opção **B** (por exemplo em `0010`), o programa termina com
**A = 6** (5 + 1). O mapa gerado é:

```
SEGMENTS
MAIN     OFFSET=000000 LENGTH=00000C
MATH     OFFSET=00000C LENGTH=000004

TSG
MAIN     000000 r
MATH     00000C r
SOMA     00000E r
DADO_EXT 00000C r

ENTRY_POINT_REL 000005
TOTAL_LENGTH 000010
```

## Linguagem assembly aceita

Formato de linha: `RÓTULO  OPERAÇÃO  OPERANDO  . comentário` — rótulo na **coluna 1** (ou nada), operação e operando
separados por espaços ou tab. Comentário começa com `.` ou `;`. `START` é interpretado em **hexadecimal**.

**Instruções**

| Formato | Instruções |
|---|---|
| 2 (registradores) | `ADDR CLEAR COMPR DIVR MULR RMO SHIFTL SHIFTR SUBR TIXR` |
| 3 / 4 (memória; `+` = formato 4) | `ADD AND COMP DIV J JEQ JGT JLT JSUB LDA LDB LDCH LDL LDS LDT LDX MUL OR RSUB STA STB STCH STL STS STT STX SUB TIX` |

Registradores: `A X L B S T F PC SW`. `SHIFTL r,n` e `SHIFTR r,n` recebem `n` de 1 a 16.

**Endereçamento:** simples (`LDA X`), imediato (`#`), indireto (`@`), indexado (`,X`), PC-relativo e
base-relativo (escolhidos pelo montador) e formato 4 (`+`).

> **Imediato:** no formato 3 vale `0..4095` (sem sinal). Valores negativos ou maiores exigem o formato 4:
> `+LDA #-5`, `+LDA #70000`.

**Diretivas:** `START END WORD RESW RESB BYTE BASE NOBASE EXTDEF EXTREF EQU`.

- `BYTE C'AB'` / `BYTE X'0F'`; `WORD` aceita expressões com `+`/`-` de números, rótulos locais e símbolos `EXTREF` (ex.: `WORD DADO_EXT+2`).
- `BASE ROTULO` (ou número) ativa o modo base-relativo quando o PC-relativo não alcança.
- `EQU 5`, `EQU *` e `EQU SIMBOLO+N` (o símbolo precisa já estar definido).
- `ORG`, `CSECT`, `LTORG` e `USE` são **reconhecidas, mas não suportadas**: o montador para com erro claro.

**Macros** (só no caminho B, pois o processador roda antes do montador):

```
SOMA2    MACRO  &A,&B          . definição: nome na coluna 1, parâmetros com &
         LDA    &A
         ADD    &B
         MEND
P        START  0
INICIO   SOMA2  X1,X2          . chamada; o rótulo vai para a 1ª linha expandida
         RSUB
```

Macros podem chamar outras macros e conter definições de outras macros.

**Módulos separados:** o `EXTDEF` lista símbolos exportados e o `EXTREF` os importados de outro módulo.
Um símbolo não pode estar nos dois ao mesmo tempo no mesmo módulo.

## Formatos de arquivo

**`.obj`** (montador → ligador), números sempre com 6 dígitos hexadecimais:

```
H <NOME> <INICIO> <TAMANHO>            cabeçalho
D <SIMBOLO> <END_REL> <r|a>            símbolo definido (relocável ou absoluto)
U <SIMBOLO> <END_REL> <W24|A20|D12> <+|->   uso de símbolo externo
T <END_REL> <QTD> <HEX>:a | <HEX>:r:<TIPO> ...   código (a = absoluta, r = relocável)
E [END_EXEC_REL]                       fim, com o ponto de entrada opcional
```

**`.map`:** segmentos (offset e tamanho de cada módulo), tabela de símbolos globais (TSG), ponto de entrada e tamanho total.

**`.exe`:** `MODE`, `ENTRY_POINT`, `LENGTH`, seção `CODE` (uma word por linha) e `RELOC_MAP` (índices relocáveis e seus tipos), terminando em `END`.

Tipos de campo relocável: `W24` (word inteira, `WORD`), `A20` (endereço do formato 4, dividido em duas words)
e `D12` (12 bits baixos do formato 3 direto).

## Testes

Sem JUnit: cada suíte é um programa com `main`. Para compilar e rodar todas:

```bash
cd "Virtual SIC Machine"
./run-tests.sh
```

Cobertura: Optab, Symtab, Montador, DefTab, NamTab, ParsedLine, MacroProcessor, Ligador (passagem 1),
instruções do Grupo 4, execução da máquina virtual e a cadeia completa (`PipelineTest`).

## Estrutura do repositório

```
Virtual SIC Machine/
├── src/
│   ├── assembler/       Montador, Optab, Dirtab, Symtab, analisador léxico, MontadorCli
│   ├── macroprocessor/  MacroProcessor, NamTab, DefTab, ArgTab, ParsedLine
│   ├── linker/          parser de .obj, passagens 1 e 2, .map e .exe
│   ├── loader/          leitor de .exe e carregador relocador
│   ├── virtualmachine/  MaquinaSic (registradores, memória, ciclo de execução)
│   ├── gui/             interface Swing
│   ├── utils/           DataUtils (conversões de 24 bits)
│   └── main/            Main (GUI) e PipelineRunner (cadeia completa)
├── test/                suítes de teste e programas .asm de exemplo
└── run-tests.sh
docs/                    relatórios de verificação e conserto
```

## Limitações conhecidas

- `ORG`, `CSECT`, `LTORG` e `USE` não são implementadas; ponto flutuante e instruções privilegiadas (`SVC`, E/S) também não.
- O processador de macros só é acionado pelo caminho B (ligar e carregar); a saída expandida não é gravada em arquivo.
- **Reiniciar** na interface zera a memória: depois dele, carregue o programa de novo.
- Uma execução é interrompida após 1.000.000 de passos (proteção contra laço infinito).
- O build por Ant/NetBeans (`build.xml`) não foi verificado nesta revisão; o `javac` direto funciona.

## Trabalho original

Disciplina de Programação de Sistemas (UFPel), prof. Anderson Priebe Ferrugem. Etapas: máquina virtual,
montador, processador de macros e ligador. Entregas em vídeo, em grupo, com o código no GitHub.
