# Relatório de conserto — branch `fix/nao-funcional` (09/12/2026)

Parte de `origin/main` = `4aac40d`. Cada item corresponde a um `NF-xx` do
[relatório NãoFuncional](RELATORIO_NAO_FUNCIONAL.md). Nada foi enviado ao GitHub: a branch está só local.

## Resultado

| | Antes (`main`) | Depois (`fix/nao-funcional`) |
|---|---|---|
| Compila | sim | sim |
| `TestesGrupo4` | 51 OK, **4 falhas** | 55 OK |
| Macro com `MACRO … MEND` no pipeline | **erro** (`MEND` não reconhecido) | A = 7 (soma de X1+X2) |
| `mont-test.txt` na GUI | nunca termina (A = `01000A`) | termina, **A = 99** |
| Suítes de teste | 6 (167 casos); não cobrem macro, montador, VM, loader, pipeline | 11 suítes, **266 casos**, todas passando |
| Novos testes contra o código antigo | — | falham como esperado: Pipeline 2, Montador 10, Macro 6, VM 4 + travou (laço infinito) |

Para rodar tudo: `cd "Virtual SIC Machine" && ./run-tests.sh`

## Consertos

### NF-01/02/03 — MacroProcessor (`macroprocessor/MacroProcessor.java`, `NamTab.java`)
- **MEND:** `getLine()` agora consome o `MEND` da expansão e busca a próxima linha, em vez de devolvê-lo para o `process()` gravar.
- **Rótulo da chamada:** `process()` guarda o rótulo da linha de chamada (`pendingLabel`) e o coloca na primeira linha expandida. Se essa linha já tiver rótulo, ou a macro for vazia e a linha seguinte tiver rótulo, o rótulo vira `ROTULO EQU *` (possível porque o NF-08 passou a suportar `EQU *`).
- **Definição aninhada:** `define()` lê de `nextDefinitionLine()`, que durante uma expansão vem da DEFTAB (com os argumentos já substituídos) e não do arquivo; o `MEND` interno não encerra a expansão. Cada expansão da macro externa redefine a interna: novo `NamTab.redefineMacro()` (o `addMacro` continua lançando erro para duplicata, comportamento testado pelo `NamTabTest`).

### NF-04/10/11 + imediato — MaquinaSic (`virtualmachine/MaquinaSic.java`)
- **SHIFTL** volta a ser rotação circular de 24 bits (`(val << n) | (val >>> (24-n))` com `val` mascarado). 55/55 do Grupo 4.
- **Proteção:** `checkAddress()` em leitura/escrita de word, `LDCH`/`STCH`, ponteiro indireto e word extra do formato 4. `step()` captura `RuntimeException` do programa simulado, escreve em `stderr` e encerra a execução (a GUI não cai). Opcode desconhecido lança erro (antes era NOP silencioso). `run()` para após 1.000.000 passos com mensagem (laço infinito não trava mais a janela).
- **TIX:** relê X depois do `+1` (trunca a 24 bits) antes de comparar, igual ao TIXR.
- **Imediato (NF-05):** só o deslocamento **PC-relativo** tem extensão de sinal de 12 bits. Imediato/direto do formato 3 é 0..4095 sem sinal (carrega endereços ≥ 2048); imediato do **formato 4** tem 20 bits com sinal (`+LDA #-1` → −1).

### NF-05/06/07/08/09 — Montador (`assembler/Montador.java`)
- **Imediato:** `verificarImediato()` rejeita F3 fora de 0..4095 e F4 fora de −524288..524287, com a sugestão "use o formato 4 (+)". **Mudança de comportamento:** `LDA #-5` deixa de montar; é `+LDA #-5`. Era o único jeito de manter `LDB #LABEL` correto acima de `0x800`; o formato 3 não tem como distinguir "−5" de "4091".
- **Saída plana (GUI):** WORD, BYTE e RESW/RESB agora entram em `getCodigoObjeto()` (RESW/RESB como words `000000`). `mont-test-result.txt` foi regenerado (o antigo não tinha os dados) e há teste comparando.
- **SHIFTL/SHIFTR r,n:** o 2º operando é número 1..16, gravado `n-1`; fora da faixa → erro claro.
- **EQU:** `EQU número` (símbolo absoluto), `EQU *` e `EQU SIMBOLO[+/-N]` (símbolo já definido). Absoluto não é PC-relativo nem relocável (`#TAM` → `010005`). Referência a símbolo ainda não definido → erro.
- **ORG, CSECT, LTORG, USE:** deixam de ser ignorados em silêncio: erro "Diretiva não suportada".
- **BASE LABEL:** `resolverBaseComRotulo()` resolve o rótulo na passagem 2; rótulo inexistente → erro. Com base definida, o modo base-relativo (`b=1`) é realmente usado quando o PC-relativo não alcança.

### NF-12 — Higiene
- 17 `.class` removidos do índice do git (`git rm --cached`) e `*.class` no `.gitignore`.
- `ParsedLineTest` movido de `src/` para `test/macroprocessor/`.
- Comentário obsoleto do `PipelineRunner` ("descomente quando…") removido.
- `TestesGrupo4` (do Cezar) entrou no repositório em `test/virtualmachine/` (pacote e import corrigidos).
- Novos: `MacroProcessorTest` (9), `MontadorTest` (16), `MaquinaSicTest` (10), `PipelineTest` (9, ponta a ponta com MAIN+MATH em `0x10`, `0x100` e `0x900`, ordem invertida, macro, dados, EQU+SHIFTL, erro de montagem, carga fora da memória) e `run-tests.sh`.

## Verificação

- `./run-tests.sh`: 11 suítes, 266 casos, 0 falhas.
- Ponta a ponta: `MAIN.asm` + `MATH.asm` → `.obj` → `.map`/`.exe` → carga → VM; A = 6, `RETADR`/`PTR_V1` relocados, programa termina por `RSUB`.
- `main.Main` abre a janela e fica 4 s sem exceção.

## O que NÃO foi verificado / limitações

- **Cliques na GUI** (menus Ligar/Carregar, Montar, Rodar): não foram exercitados; só a lógica que eles chamam (`PipelineRunner`, `Montador`, `MaquinaSic`) está coberta por testes. `Rodar` ainda executa na thread da interface: o limite de 1.000.000 passos evita o travamento eterno, mas um laço longo ainda congela a janela por um instante.
- **Build NetBeans/Ant:** não testado (`ant` não está instalado aqui). O `javac` direto compila tudo.
- `Reiniciar` na GUI chama `resetar()`, que apaga a memória: depois de "Ligar e Carregar" é preciso carregar de novo (comportamento já existente, não alterado).
- A saída do MacroProcessor fica em memória no pipeline; o enunciado fala em gravar `MASMAPRG.ASM`. Não implementado (não afeta o resultado).
- `BASE <número>` continua sem relocação: o número é tratado como valor absoluto do registrador B.
- Nada foi enviado ao GitHub. Para publicar: `git push -u origin fix/nao-funcional` e abrir PR.
