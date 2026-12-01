package virtualmachine;

public interface Maquina {
    void step();
    void run();
    Snapshot getMachineStateSnapshot();
    void compilar(String codigoTxt, boolean formatoPalavra);
    void resetar();

    int getMemorySizeWords();
    void carregarPalavra(int wordAddress, int word24);
    void setPC(int pcAddress);
}