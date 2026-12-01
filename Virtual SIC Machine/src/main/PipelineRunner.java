package main;

import assembler.Montador;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import linker.ExecutableImage;
import loader.ExecutableFileParser;
import loader.LoadResult;
import loader.RelocatingLoader;
import macroprocessor.MacroProcessor;
import virtualmachine.Maquina;

public class PipelineRunner {

    @FunctionalInterface
    public interface LinkerStage {
        ExecutableImage link(List<Path> objFiles, Path mapOutput, Path exeOutput) throws IOException;
    }

    public record PipelineResult(
        List<Path> objectFiles,
        Path mapFile,
        Path executableFile,
        ExecutableImage image,
        LoadResult loadResult
    ) {}

    private final ExecutableFileParser exeParser;
    private final RelocatingLoader loader;

    public PipelineRunner() {
        this.exeParser = new ExecutableFileParser();
        this.loader = new RelocatingLoader();
    }

    /**
     * Executa as etapas 1 e 2 da cadeia: MacroProcessor + Montador em cada arquivo .asm,
     * salvando os respectivos .obj em outputDir.
     */
    public List<Path> preprocessAndAssemble(List<Path> asmFiles, Path outputDir) throws IOException {
        Files.createDirectories(outputDir);
        List<Path> objFiles = new ArrayList<>();

        for (Path asmFile : asmFiles) {
            String expandedSource = expandMacros(asmFile);

            Montador montador = new Montador();
            montador.montar(expandedSource);

            String baseName = stripExtension(asmFile.getFileName().toString());
            Path objPath = outputDir.resolve(baseName + ".obj");
            montador.salvarArquivoObjeto(objPath);
            objFiles.add(objPath);
        }

        return objFiles;
    }

    /**
     * Executa a cadeia completa:
     * (1) MacroProcessor -> (2) Montador -> (3) Ligador (P1 + P2) -> (4) RelocatingLoader -> MaquinaSic.
     */
    public PipelineResult runPipeline(
        List<Path> asmFiles,
        int progAddr,
        Path outputDir,
        Maquina vm,
        LinkerStage linkerStage
    ) throws IOException {
        if (asmFiles == null || asmFiles.isEmpty()) {
            throw new IllegalArgumentException("Informe pelo menos um arquivo .asm.");
        }
        if (linkerStage == null) {
            throw new IllegalArgumentException("Estágio do ligador (Partes 2 e 3) não fornecido.");
        }

        // Etapas 1 e 2: MacroProcessor + Montador
        List<Path> objFiles = preprocessAndAssemble(asmFiles, outputDir);

        // Etapa 3: Ligador (Passagem 1 + Passagem 2) gerando .map e .exe
        Path mapFile = outputDir.resolve("PROGRAMA.map");
        Path exeFile = outputDir.resolve("PROGRAMA.exe");
        ExecutableImage image = linkerStage.link(objFiles, mapFile, exeFile);

        // Se o ligador gravou o .exe em disco e retornou null, reconstrói via parser
        if (image == null) {
            image = exeParser.parse(exeFile);
        }

        // Etapa 4: Carregador em Passagem Única na MaquinaSic
        LoadResult loadResult = loader.load(image, progAddr, vm);

        return new PipelineResult(objFiles, mapFile, exeFile, image, loadResult);
    }

    /**
     * Carrega diretamente um arquivo .exe já ligado na VM em progAddr.
     */
    public LoadResult loadExecutable(Path exeFile, int progAddr, Maquina vm) throws IOException {
        return loader.load(exeFile, progAddr, vm);
    }

    private String expandMacros(Path asmFile) throws IOException {
        MacroProcessor macroProcessor = new MacroProcessor();
        StringWriter stringWriter = new StringWriter();

        try (BufferedReader reader = Files.newBufferedReader(asmFile, StandardCharsets.UTF_8);
             BufferedWriter writer = new BufferedWriter(stringWriter)) {
            macroProcessor.process(reader, writer);
            writer.flush();
        }

        return stringWriter.toString();
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return (dot > 0) ? fileName.substring(0, dot) : fileName;
    }

    /*
     * =========================================================================
     * INTEGRAÇÃO FINAL COM AS PARTES 2 E 3 (descomente quando o pacote linker
     * estiver completo com ObjectFileParser, LinkerPass1, MapFileWriter,
     * LinkerPass2 e ExecutableFileWriter):
     * =========================================================================
     *
     * public PipelineResult runPipeline(List<Path> asmFiles, int progAddr, Path outputDir, Maquina vm)
     *         throws IOException {
     *     return runPipeline(asmFiles, progAddr, outputDir, vm, defaultLinkerStage());
     * }
     *
     * public static LinkerStage defaultLinkerStage() {
     *     return (objFiles, mapOutput, exeOutput) -> {
     *         linker.ObjectFileParser objParser = new linker.ObjectFileParser();
     *         List<linker.ObjectModule> modules = new ArrayList<>();
     *         for (Path objPath : objFiles) {
     *             modules.add(objParser.parse(objPath));
     *         }
     *
     *         linker.Pass1Result pass1 = new linker.LinkerPass1().run(modules);
     *         new linker.MapFileWriter().write(pass1, mapOutput);
     *
     *         ExecutableImage image = new linker.LinkerPass2().run(pass1);
     *         new linker.ExecutableFileWriter().write(image, exeOutput);
     *         return image;
     *     };
     * }
     */
}