/*
 * TESTES DO GRUPO 4 - Operações Puras de Registrador (Formato 2)
 *
 * Executa cada instrução pelo caminho real da máquina (compilar -> step -> compute)
 * e verifica: valor do registrador destino, avanço do PC em 1 palavra, ausência
 * de efeitos colaterais em outros registradores e o Condition Code (COMPR/TIXR).
 *
 * Usa reflexão apenas para LER/PREPARAR os registradores, pois o Snapshot da
 * máquina não expõe PC/SW nos índices corretos e o campo é privado.
 *
 * COMO RODAR (a partir da pasta "Virtual SIC Machine/src" do projeto):
 *
 *   mkdir -p test && cp /home/veleda/Projects/MinhaParte/TestesGrupo4.java test/
 *   javac -d /tmp/sicout $(find . -name '*.java' ! -name OpMap.java ! -name OP.java ! -name OpCode.java)
 *   java -cp /tmp/sicout test.TestesGrupo4
 *
 * (OpMap/OP/OpCode são arquivos marcados "FORA DE USO" pela equipe e ficam fora.)
 * Não deixe a pasta test/ dentro do projeto na hora do commit.
 */
package virtualmachine;
import java.lang.reflect.Field;
import java.util.*;

public class TestesGrupo4 {
  static final int A=0,X=1,L=2,B=3,S=4,T=5,F=6,PC=8,SW=9;
  static final String[] NOME={"A","X","L","B","S","T","F","?","PC","SW"};
  static int ok=0, falhas=0;
  static MaquinaSic m = new MaquinaSic();
  static Registrador[] regs;

  static int s24(int v){ v&=0xFFFFFF; return (v&0x800000)!=0 ? v|0xFF000000 : v; }
  static int get(int r){ return regs[r].getIntVal(); }

  /** Carrega uma única instrução, prepara os registradores, executa 1 step
   *  e verifica: registrador alvo, PC+1 e que nenhum outro registrador mudou. */
  static void caso(String desc, String hex, int[][] init, int alvo, int esperado) {
    m.compilar(hex, true);
    for (int[] p : init) regs[p[0]].setIntVal(p[1]);
    int[] antes = new int[10]; for (int i=0;i<10;i++) antes[i]=get(i);
    m.step();
    List<String> erros = new ArrayList<>();
    if (alvo >= 0 && get(alvo) != s24(esperado))
      erros.add(String.format("%s=%d (0x%06X), esperado %d (0x%06X)", NOME[alvo], get(alvo), get(alvo)&0xFFFFFF, s24(esperado), esperado&0xFFFFFF));
    if (get(PC) != antes[PC]+1) erros.add("PC não avançou 1 palavra: "+get(PC));
    for (int i=0;i<10;i++) if (i!=alvo && i!=PC && i!=SW && get(i)!=antes[i]) erros.add("efeito colateral em "+NOME[i]);
    if (alvo!=SW && get(SW)!=antes[SW]) erros.add("SW/CC alterado indevidamente");
    registra(desc, erros);
  }

  static void casoCC(String desc, String hex, int[][] init, String ccEsperado, int xEsperado) {
    m.compilar(hex, true);
    for (int[] p : init) regs[p[0]].setIntVal(p[1]);
    int swAntes = get(SW);
    m.step();
    List<String> erros = new ArrayList<>();
    String cc = m.getMachineStateSnapshot().cc.name();
    if (!cc.equals(ccEsperado)) erros.add("CC="+cc+", esperado "+ccEsperado);
    if ((get(SW)&~3) != (swAntes&~3)) erros.add("bits do SW fora do CC foram alterados");
    if (xEsperado != Integer.MIN_VALUE && get(X)!=xEsperado) erros.add("X="+get(X)+", esperado "+xEsperado);
    registra(desc, erros);
  }

  static void registra(String desc, List<String> erros) {
    if (erros.isEmpty()) { ok++; System.out.println("  OK    "+desc); }
    else { falhas++; System.out.println("  FALHA "+desc+" -> "+erros); }
  }

  public static void main(String[] a) throws Exception {
    Field f = MaquinaSic.class.getDeclaredField("registradores"); f.setAccessible(true);
    regs = (Registrador[]) f.get(m);

    System.out.println("ADDR (90)");
    caso("5 + 7",                    "900400", new int[][]{{A,7},{S,5}}, S, 12);
    caso("-1 + 1 = 0",               "900400", new int[][]{{A,1},{S,-1}}, S, 0);
    caso("0x7FFFFF + 1 estoura 24b", "900400", new int[][]{{A,1},{S,0x7FFFFF}}, S, 0x800000);
    caso("ADDR A,A dobra",           "900000", new int[][]{{A,21}}, A, 42);
    caso("ADDR B,T",                 "903500", new int[][]{{B,100},{T,-30}}, T, 70);

    System.out.println("SUBR (94)");
    caso("3 - 10 = -7",              "945400", new int[][]{{T,10},{S,3}}, S, -7);
    caso("SUBR A,A = 0",             "940000", new int[][]{{A,999}}, A, 0);
    caso("0 - (-0x800000) estoura",  "940300", new int[][]{{A,0x800000}}, B, 0x800000);

    System.out.println("MULR (98)");
    caso("6 * 7",                    "985400", new int[][]{{T,6},{S,7}}, S, 42);
    caso("-3 * 4 = -12",             "985400", new int[][]{{T,-3},{S,4}}, S, -12);
    caso("-3 * -4 = 12",             "985400", new int[][]{{T,-3},{S,-4}}, S, 12);
    caso("0x1000*0x1000 trunca = 0", "985400", new int[][]{{T,0x1000},{S,0x1000}}, S, 0);
    caso("x * 0 = 0",                "985400", new int[][]{{T,0},{S,1234}}, S, 0);

    System.out.println("DIVR (9C)");
    caso("7 / 2 = 3",                "9C5400", new int[][]{{T,2},{S,7}}, S, 3);
    caso("-7 / 2 = -3 (trunca p/ 0)","9C5400", new int[][]{{T,2},{S,-7}}, S, -3);
    caso("7 / -2 = -3",              "9C5400", new int[][]{{T,-2},{S,7}}, S, -3);
    caso("2 / 7 = 0",                "9C5400", new int[][]{{T,7},{S,2}}, S, 0);
    caso("divisão por zero não altera r2", "9C5400", new int[][]{{T,0},{S,77}}, S, 77);
    caso("-0x800000 / -1 estoura",   "9C5400", new int[][]{{T,-1},{S,0x800000}}, S, 0x800000);

    System.out.println("COMPR (A0)");
    casoCC("3 : 5 -> Menor",          "A00500", new int[][]{{A,3},{T,5}}, "Menor", Integer.MIN_VALUE);
    casoCC("5 : 5 -> Igual",          "A00500", new int[][]{{A,5},{T,5}}, "Igual", Integer.MIN_VALUE);
    casoCC("9 : 5 -> Maior",          "A00500", new int[][]{{A,9},{T,5}}, "Maior", Integer.MIN_VALUE);
    casoCC("-1 : 1 -> Menor (sinal)", "A00500", new int[][]{{A,-1},{T,1}}, "Menor", Integer.MIN_VALUE);
    casoCC("0x7FFFFF : -0x800000 -> Maior", "A00500", new int[][]{{A,0x7FFFFF},{T,0x800000}}, "Maior", Integer.MIN_VALUE);
    casoCC("preserva bits altos do SW","A00500", new int[][]{{SW,0xABCD02},{A,1},{T,1}}, "Igual", Integer.MIN_VALUE);
    caso  ("COMPR não altera registradores", "A00500", new int[][]{{A,1},{T,2}}, -1, 0);

    System.out.println("TIXR (B8)");
    casoCC("X=3,T=5 -> X=4 Menor",    "B85000", new int[][]{{X,3},{T,5}}, "Menor", 4);
    casoCC("X=4,T=5 -> X=5 Igual",    "B85000", new int[][]{{X,4},{T,5}}, "Igual", 5);
    casoCC("X=5,T=5 -> X=6 Maior",    "B85000", new int[][]{{X,5},{T,5}}, "Maior", 6);
    casoCC("X=-1,A=0 -> X=0 Igual",   "B80000", new int[][]{{X,-1},{A,0}}, "Igual", 0);
    casoCC("TIXR X compara X com X",  "B81000", new int[][]{{X,7}}, "Igual", 8);
    casoCC("X=0x7FFFFF estoura -> Menor","B80000", new int[][]{{X,0x7FFFFF},{A,0}}, "Menor", s24(0x800000));

    System.out.println("CLEAR (B4)");
    int[] rs={A,X,L,B,S,T,F};
    for (int r : rs) caso("CLEAR "+NOME[r], String.format("B4%X000", r), new int[][]{{r,-12345}}, r, 0);

    System.out.println("RMO (AC)");
    caso("RMO A,B",                  "AC0300", new int[][]{{A,-42},{B,7}}, B, -42);
    caso("RMO S,X",                  "AC4100", new int[][]{{S,0x123456}}, X, 0x123456);
    caso("RMO A,A (nada muda)",      "AC0000", new int[][]{{A,55}}, A, 55);

    System.out.println("SHIFTL (A4) - circular");
    caso("1 << 1 = 2",               "A40000", new int[][]{{A,1}}, A, 2);
    caso("0x800000 << 1 -> 1 (volta)","A40000", new int[][]{{A,0x800000}}, A, 1);
    caso("0xABCDEF << 4 = 0xBCDEFA", "A40300", new int[][]{{A,0xABCDEF}}, A, 0xBCDEFA);
    caso("0x123456 << 16 = 0x561234","A40F00", new int[][]{{A,0x123456}}, A, 0x561234);
    caso("0xFFFFFF << 5 = 0xFFFFFF", "A40400", new int[][]{{A,-1}}, A, -1);
    caso("SHIFTL T,8",               "A45700", new int[][]{{T,0x0000FF}}, T, 0x00FF00);

    System.out.println("SHIFTR (A8) - aritmético");
    caso("0x100 >> 4 = 0x10",        "A80300", new int[][]{{A,0x100}}, A, 0x10);
    caso("0x800000 >> 1 = 0xC00000", "A80000", new int[][]{{A,0x800000}}, A, 0xC00000);
    caso("-1 >> 16 = -1",            "A80F00", new int[][]{{A,-1}}, A, -1);
    caso("0x7FFFFF >> 16 = 0x7F",    "A80F00", new int[][]{{A,0x7FFFFF}}, A, 0x7F);
    caso("-16 >> 2 = -4",            "A84100", new int[][]{{S,-16}}, S, -4);
    caso("1 >> 1 = 0",               "A80000", new int[][]{{A,1}}, A, 0);

    // Programa inteiro, sem manipular registradores por fora: 5! = 120
    System.out.println("Programa: fatorial de 5 só com F2 (+ LDA imediato)");
    m.compilar(String.join(" ",
      "010005","AC0400",   // LDA #5 ; RMO A,S    (S = contador = 5)
      "010001","AC0500",   // LDA #1 ; RMO A,T    (T = 1, decremento)
      "010001",            // LDA #1              (A = acumulador = 1)
      "984000","945400",   // MULR S,A ; SUBR T,S  (A=5, S=4)
      "984000","945400",   // A=20, S=3
      "984000","945400",   // A=60, S=2
      "984000","945400",   // A=120, S=1
      "A04500"             // COMPR S,T -> Igual (S==1)
    ), true);
    for (int i=0;i<14;i++) m.step();
    List<String> e = new ArrayList<>();
    if (get(A)!=120) e.add("A="+get(A));
    if (get(S)!=1) e.add("S="+get(S));
    if (get(PC)!=14) e.add("PC="+get(PC));
    if (!m.getMachineStateSnapshot().cc.name().equals("Igual")) e.add("CC");
    registra("A = 120, S = 1, PC = 14, CC = Igual", e);

    System.out.printf("%n%d OK, %d falhas%n", ok, falhas);
    if (falhas>0) System.exit(1);
  }
}
