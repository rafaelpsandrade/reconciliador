package dev.rafael.reconcile;

import dev.rafael.reconcile.Reconciliation.Status;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

@Command(name = "reconciliador", mixinStandardHelpOptions = true, version = "1.0.0",
         description = "Compara lançamentos internos com o extrato de um processador de pagamentos.")
public class ReconcileCommand implements Callable<Integer> {

    @Option(names = "--ledger", required = true, description = "CSV dos lançamentos internos.")
    private Path ledger;

    @Option(names = "--processor", required = true, description = "CSV do processador.")
    private Path processor;

    @Option(names = "--output", required = true, description = "Arquivo CSV de saída.")
    private Path output;

    @Spec
    private picocli.CommandLine.Model.CommandSpec spec;

    public static void main(String[] args) {
        System.exit(new CommandLine(new ReconcileCommand()).execute(args));
    }

    @Override
    public Integer call() {
        try {
            if (sameFile(output, ledger) || sameFile(output, processor)) {
                throw new IllegalArgumentException("O arquivo de saída deve ser diferente dos arquivos de entrada.");
            }

            var rows = Reconciliation.compare(ReconciliationCsv.read(ledger), ReconciliationCsv.read(processor));
            ReconciliationCsv.write(output, rows);
            var counts = new EnumMap<Status, Integer>(Status.class);
            rows.forEach(row -> counts.merge(row.status(), 1, Integer::sum));
            var out = spec.commandLine().getOut();
            for (var status : Status.values()) {
                out.printf("%s: %d%n", status, counts.getOrDefault(status, 0));
            }
            out.println("Relatório: " + output);
            return counts.getOrDefault(Status.MATCH, 0) == rows.size() ? 0 : 1;
        } catch (IllegalArgumentException | IOException error) {
            spec.commandLine().getErr().println("Erro: " + error.getMessage());
            return 2;
        }
    }

    private boolean sameFile(Path first, Path second) throws IOException {
        return first.toAbsolutePath().normalize().equals(second.toAbsolutePath().normalize())
                || (Files.exists(first) && Files.exists(second) && Files.isSameFile(first, second));
    }
}
