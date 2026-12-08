package gui;

import java.awt.BorderLayout;
import java.io.File;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import virtualmachine.MaquinaSic;
import assembler.Montador;

//emergency
import main.PipelineRunner;
import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

public class AppPanel extends JPanel {

    EUserState currentState = EUserState.CLEAN_STATE;
    private Thread thread = null;
    private volatile boolean isRunning = false;
    private volatile MaquinaSic sicMachine = null;
    private volatile Montador assembler = null;
    private JMenuBar menuBar;

    private Window window;
    private ExecutionPanel executionPanel;
    JMenu fileMenu, compileMenu, assemblyMenu, machineMenu, optionsMenu, themesMenu, exitMenu;

    private void start() {
        thread = new Thread(() -> run());
        thread.start();
        isRunning = true;
    }

    private void stop() {
        isRunning = false;
    }

    private void run() {
        final double TARGET_FPS = 10;
        final long OPTIMAL_TIME = 1000000000L / (long) TARGET_FPS;

        while (isRunning) {
            long startTime = System.nanoTime();

            update();

            long updateTime = System.nanoTime() - startTime;
            long sleepTime = (OPTIMAL_TIME - updateTime) / 1000000L;

            if (sleepTime > 0) {
                try {
                    Thread.sleep(sleepTime);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private void update() {
        if (sicMachine == null || executionPanel == null || assembler == null) {
            return;
        }
        executionPanel.update(sicMachine.getMachineStateSnapshot(), currentState);
        updateGuards();
        updateThemeColors();
    }

    public AppPanel(Window window) {
        this.window = window;
        init();
        start();
    }

    private void init() {
        setLayout(new BorderLayout());
        createMenuBar();
        add(menuBar, BorderLayout.NORTH);

        executionPanel = new ExecutionPanel();
        add(executionPanel, BorderLayout.CENTER);
    }

    private void createMenuBar() {
        menuBar = new JMenuBar();

        fileMenu = new JMenu("Arquivo");
        JMenuItem loadFileItem = new JMenuItem("Carregar arquivo");
        JMenuItem exportFileResultItem = new JMenuItem("Exportar resultado");
        fileMenu.add(loadFileItem);
        fileMenu.add(exportFileResultItem);
        
        //
        JMenuItem linkAndLoadItem = new JMenuItem("Ligar e Carregar módulos (.asm)");
        JMenuItem loadExeItem = new JMenuItem("Carregar executável (.exe)");
        fileMenu.addSeparator();
        fileMenu.add(linkAndLoadItem);
        fileMenu.add(loadExeItem);

        compileMenu = new JMenu("Compilar");
        JMenuItem compileItem = new JMenuItem("Compilar código de máquina");

        compileMenu.add(compileItem);

        assemblyMenu = new JMenu("Montar");
        JMenuItem AssemblyItem = new JMenuItem("Montar código");

        assemblyMenu.add(AssemblyItem);

        machineMenu = new JMenu("Maquina");
        JMenuItem runItem = new JMenuItem("Rodar");
        JMenuItem stepItem = new JMenuItem("Passo");
        JMenuItem resetItem = new JMenuItem("Reiniciar");

        machineMenu.add(runItem);
        machineMenu.add(stepItem);
        machineMenu.add(resetItem);

        optionsMenu = new JMenu("Opções");
        themesMenu = new JMenu("Temas");
        JMenuItem themeOriginalItem = new JMenuItem("Original");
        JMenuItem themeOriginalPlusItem = new JMenuItem("Original Plus (Padrão)");
        JMenuItem themeAsiaItem = new JMenuItem("Ásia");
        JMenuItem themeHotdogItem = new JMenuItem("Cachorro Quente");
        JMenuItem themeTanItem = new JMenuItem("Bronzeado");
        JMenuItem themeConstantinopleItem = new JMenuItem("Contantinopla");
        JMenuItem themeNightItem = new JMenuItem("Noite");

        optionsMenu.add(themesMenu);
        themesMenu.add(themeOriginalItem);
        themesMenu.add(themeOriginalPlusItem);
        themesMenu.add(themeAsiaItem);
        themesMenu.add(themeHotdogItem);
        themesMenu.add(themeTanItem);
        themesMenu.add(themeConstantinopleItem);
        themesMenu.add(themeNightItem);

        exitMenu = new JMenu("Sair");
        JMenuItem exitItem = new JMenuItem("Sair do programa");
        exitMenu.add(exitItem);

        menuBar.add(fileMenu);
        menuBar.add(compileMenu);
        menuBar.add(assemblyMenu);
        menuBar.add(machineMenu);
        menuBar.add(optionsMenu);
        menuBar.add(exitMenu);

        //######################################################
        //  ACTION LISTENERS
        //######################################################
        loadFileItem.addActionListener(e -> {
            openFile();
            if (!executionPanel.getFileContent().equals("")) {
                currentState = EUserState.FILE_LOADED_STATE;
            }
        });
        exportFileResultItem.addActionListener(e -> {
            //System.out.println("EXPORTAR");
        });

        compileItem.addActionListener(e -> {
            //System.out.println("COMPILAR");
            currentState = EUserState.CODE_COMPILED_STATE;
            String code = executionPanel.getCurrentString();
            sicMachine.compilar(code, true);
        });

        AssemblyItem.addActionListener(e -> {
            //System.out.println("MONTAR");
            currentState = EUserState.CODE_ASSEMBLED_STATE;
            assembler.montar(executionPanel.getFileContent());
            executionPanel.setCurrentString(assembler.getCodigoObjeto());
        });

        runItem.addActionListener(e -> {
            //System.out.println("RODAR");
            currentState = EUserState.MACHINE_RUNNING_STATE;
            sicMachine.run();
        });
        stepItem.addActionListener(e -> {
            //System.out.println("PASSO");
            currentState = EUserState.MACHINE_RUNNING_STATE;
            sicMachine.step();
        });
        resetItem.addActionListener(e -> {
            //System.out.println("REINICIAR");
            currentState = EUserState.FILE_LOADED_STATE;
            sicMachine.resetar();
        });

        themeOriginalItem.addActionListener(e -> {
            Palette.setCurrentePalette("original");
            executionPanel.setDarkLabelsColor(false);
        });

        themeOriginalPlusItem.addActionListener(e -> {
            Palette.setCurrentePalette("originalPlus");
            executionPanel.setDarkLabelsColor(false);
        });

        themeAsiaItem.addActionListener(e -> {
            Palette.setCurrentePalette("asia");
            executionPanel.setDarkLabelsColor(false);
        });

        themeHotdogItem.addActionListener(e -> {
            Palette.setCurrentePalette("hotdog");
            executionPanel.setDarkLabelsColor(false);
        });

        themeTanItem.addActionListener(e -> {
            Palette.setCurrentePalette("tan");
            executionPanel.setDarkLabelsColor(false);
        });

        themeConstantinopleItem.addActionListener(e -> {
            Palette.setCurrentePalette("constantinople");
            executionPanel.setDarkLabelsColor(false);
        });

        themeNightItem.addActionListener(e -> {
            Palette.setCurrentePalette("night");
            executionPanel.setDarkLabelsColor(true);
        });

        exitItem.addActionListener(e -> System.exit(0));
        
        //
        linkAndLoadItem.addActionListener(e -> ligarECarregarModulos());
        loadExeItem.addActionListener(e -> carregarExecutavel());
    }

    private void openFile() {
        String userHome = System.getProperty("user.home");
        File desktop = new File(userHome, "Desktop");

        JFileChooser fileChooser = new JFileChooser(desktop);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Arquivos de Texto (*.txt)", "txt");
        fileChooser.setFileFilter(filter);
        fileChooser.setAcceptAllFileFilterUsed(false);
        int res = fileChooser.showOpenDialog(this);

        if (res == JFileChooser.APPROVE_OPTION) {
            executionPanel.setCurrentFile(fileChooser.getSelectedFile());
        }
    }

    private void updateGuards() {
        switch (currentState) {
            case CLEAN_STATE:
                fileMenu.setEnabled(true);
                compileMenu.setEnabled(false);
                assemblyMenu.setEnabled(false);
                machineMenu.setEnabled(false);
                optionsMenu.setEnabled(true);
                break;
            case FILE_LOADED_STATE:
                fileMenu.setEnabled(true);
                compileMenu.setEnabled(false);
                assemblyMenu.setEnabled(true);
                machineMenu.setEnabled(false);
                optionsMenu.setEnabled(true);
                break;
            case CODE_ASSEMBLED_STATE:
                fileMenu.setEnabled(true);
                compileMenu.setEnabled(true);
                assemblyMenu.setEnabled(false);
                machineMenu.setEnabled(false);
                optionsMenu.setEnabled(true);
                break;
            case CODE_COMPILED_STATE:
                fileMenu.setEnabled(true);
                compileMenu.setEnabled(false);
                assemblyMenu.setEnabled(false);
                machineMenu.setEnabled(true);
                optionsMenu.setEnabled(true);
                break;
            case MACHINE_RUNNING_STATE:
                fileMenu.setEnabled(false);
                compileMenu.setEnabled(false);
                assemblyMenu.setEnabled(false);
                machineMenu.setEnabled(true);
                optionsMenu.setEnabled(false);
                break;
            default:
                throw new AssertionError();
        }
    }

    public void setSicMachine(MaquinaSic sicMachine) {
        this.sicMachine = sicMachine;
    }

    public void setAssembler(Montador assembler) {
        this.assembler = assembler;
    }

    private void updateThemeColors() {
        String currentPalette = Palette.getCurrentePalette();
        window.setBackgroundColor(Palette.BACKGROUND.getColor(currentPalette));
        this.setBackground(Palette.BACKGROUND.getColor(currentPalette));
        executionPanel.setPrimaryPanelsBackground(Palette.PRIMARY.getColor(currentPalette));
        executionPanel.setSecondaryPanelsBackground(Palette.SECONDARY.getColor(currentPalette));
        executionPanel.setTablesBackground(Palette.PRIMARY.getColor(currentPalette));
    }
    
    //emergency
    private void ligarECarregarModulos() {
        JFileChooser chooser = criarFileChooser("Arquivos Assembly (*.asm, *.txt)", true, "asm", "txt");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
    
        File[] selectedFiles = chooser.getSelectedFiles();
        if (selectedFiles == null || selectedFiles.length == 0) {
            return;
        }
    
        Integer progAddr = solicitarProgAddr();
        if (progAddr == null) {
            return;
        }
    
        try {
            List<Path> asmPaths = Arrays.stream(selectedFiles)
                    .map(File::toPath)
                    .toList();
        
            Path outputDir = selectedFiles[0].toPath().getParent().resolve("saida_gui");

            // Garante memória zerada, L = -1 (sentinela) e executionEnded = false antes do loader
            sicMachine.resetar();
        
            PipelineRunner runner = new PipelineRunner();
            PipelineRunner.PipelineResult result = runner.runPipeline(
                    asmPaths,
                    progAddr,
                    outputDir,
                    sicMachine
            );

            // Destrava o menu Maquina (Rodar / Passo / Reiniciar) e atualiza o painel de status
            currentState = EUserState.CODE_COMPILED_STATE;

            JOptionPane.showMessageDialog(
                    this,
                    String.format(
                            "Ligação e carga concluídas!%n"
                            + "Módulos: %d%n"
                            + "Endereço base (progAddr): #%04X%n"
                            + "Mapa gerado: %s%n"
                            + "Executável gerado: %s%n"
                            + "LoadResult: %s",
                            asmPaths.size(),
                            progAddr,
                            result.mapFile().getFileName(),
                            result.executableFile().getFileName(),
                            result.loadResult()
                    ),
                   "Ligador / Carregador",
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Erro ao ligar/carregar módulos:\n" + ex.getMessage(),
                    "Erro no Pipeline",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }
    
    private void carregarExecutavel() {
        JFileChooser chooser = criarFileChooser("Executável SIC/XE (*.exe)", false, "exe");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
    
        Integer progAddr = solicitarProgAddr();
        if (progAddr == null) {
            return;
        }

        try {
            Path exePath = chooser.getSelectedFile().toPath();
        
            sicMachine.resetar();
        
            PipelineRunner runner = new PipelineRunner();
            var loadResult = runner.loadExecutable(exePath, progAddr, sicMachine);
        
            currentState = EUserState.CODE_COMPILED_STATE;
        
            JOptionPane.showMessageDialog(
                    this,
                    String.format(
                            "Executável carregado em #%04X!%nLoadResult: %s",
                            progAddr,
                            loadResult
                    ),
                    "Carregador",
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Erro ao carregar executável:\n" + ex.getMessage(),
                    "Erro no Carregador",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }
    
    private JFileChooser criarFileChooser(String descricao, boolean multiSelect, String... extensoes) {
        File baseDir = new File(System.getProperty("user.home"), "Desktop");
        JFileChooser chooser = new JFileChooser(baseDir);
        chooser.setMultiSelectionEnabled(multiSelect);
        chooser.setFileFilter(new FileNameExtensionFilter(descricao, extensoes));
        chooser.setAcceptAllFileFilterUsed(true);
        return chooser;
    }

    private Integer solicitarProgAddr() {
        String input = JOptionPane.showInputDialog(
                this,
                "Informe o endereço inicial de carga (PROGADDR em hexadecimal, ex: 0100):",
                "0100"
        );
        if (input == null) {
            return null; // Cancelado pelo usuário
        }
    
        String limpo = input.trim().replace("#", "").replace("0x", "").replace("0X", "");
        try {
            int addr = Integer.parseInt(limpo, 16);
            if (addr < 0 || addr >= sicMachine.getMemorySizeWords()) {
                throw new IllegalArgumentException("Fora dos limites da memória.");
            }
            return addr;
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Endereço inválido. Digite um valor hexadecimal entre 0000 e 0FFE.",
                    "Endereço inválido",
                    JOptionPane.ERROR_MESSAGE
            );
            return null;
        }
    }
}
