package assembler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Uso: java assembler.MontadorCli MAIN.asm MATH.asm
 * Para cada .asm gera o .obj de mesmo nome na mesma pasta.
 */
public class MontadorCli {

    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("Uso: java assembler.MontadorCli <arquivo.asm> [outro.asm ...]");
            System.exit(1);
        }

        boolean falhou = false;
        for (String arg : args) {
            try {
                Path entrada = Paths.get(arg);
                String fonte = new String(Files.readAllBytes(entrada), StandardCharsets.UTF_8);

                Montador montador = new Montador();
                montador.montar(fonte);

                String nome = entrada.getFileName().toString();
                int ponto = nome.lastIndexOf('.');
                String base = ponto > 0 ? nome.substring(0, ponto) : nome;
                Path saida = entrada.resolveSibling(base + ".obj");

                montador.salvarArquivoObjeto(saida);
                System.out.println(nome + " -> " + saida);
            } catch (IOException | RuntimeException e) {
                System.err.println("Erro em " + arg + ": " + e.getMessage());
                falhou = true;
            }
        }
        if (falhou) {
            System.exit(1);
        }
    }
}