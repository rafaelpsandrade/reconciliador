package dev.rafael.reconcile;

import static org.junit.jupiter.api.Assertions.*;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

class ReconcileCommandTest {

    @TempDir Path dir;

    @Test
    void classifiesAllCasesAndOrdersRowsByReference() throws Exception {
        var ledger = file("ledger.csv", """
                reference,amount,currency
                D,9.00,BRL
                C,8.00,USD
                B,-12.04,BRL
                A,42,BRL
                """);
        var processor = file("processor.csv", """
                currency,reference,amount
                BRL,E,3
                BRL,A,42.00
                BRL,B,-12.05
                EUR,C,8.00
                """);
        var target = dir.resolve("report.csv");

        var result = run(ledger, processor, target);

        assertEquals(1, result.exit());
        assertEquals("", result.error());
        assertEquals("""
                reference,status,ledger_amount,ledger_currency,processor_amount,processor_currency
                A,MATCH,42.00,BRL,42.00,BRL
                B,AMOUNT_MISMATCH,-12.04,BRL,-12.05,BRL
                C,CURRENCY_MISMATCH,8.00,USD,8.00,EUR
                D,LEDGER_ONLY,9.00,BRL,,
                E,PROCESSOR_ONLY,,,3.00,BRL
                """, Files.readString(target).replace("\r\n", "\n"));
    }

    @Test
    void acceptsUtf8BomQuotedReferencesAndEquivalentScales() throws Exception {
        var ledger = file("ledger.csv", "\uFEFFreference,amount,currency\n\"REC,01\",2,BRL\n");
        var processor = file("processor.csv", "reference,amount,currency\n\"REC,01\",2.00,brl\n");
        var output = dir.resolve("report.csv");

        assertEquals(0, run(ledger, processor, output).exit());
        assertTrue(Files.readString(output).contains("\"REC,01\",MATCH,2.00,BRL,2.00,BRL"));
    }

    @Test
    void refusesDuplicatesWithoutOverwritingAnExistingReport() throws Exception {
        var ledger = file("ledger.csv", "reference,amount,currency\nA,1,BRL\nA,2,BRL\n");
        var processor = file("processor.csv", "reference,amount,currency\nA,1,BRL\n");
        var output = file("report.csv", "existing report");

        var result = run(ledger, processor, output);

        assertEquals(2, result.exit());
        assertTrue(result.error().contains("duplicada"));
        assertEquals("existing report", Files.readString(output));
    }

    @Test
    void rejectsExcessCurrencyPrecision() throws Exception {
        var ledger = file("ledger.csv", "reference,amount,currency\nA,1.001,BRL\n");
        var processor = file("processor.csv", "reference,amount,currency\nA,1,BRL\n");
        var result = run(ledger, processor, dir.resolve("report.csv"));

        assertEquals(2, result.exit());
        assertTrue(result.error().contains("precisão excessiva"));
    }

    @Test
    void protectsCsvReferencesWhenOpenedInASpreadsheet() throws Exception {
        var ledger = file("ledger.csv", "reference,amount,currency\n=1+1,1,BRL\n");
        var processor = file("processor.csv", "reference,amount,currency\n");
        var output = dir.resolve("report.csv");

        assertEquals(1, run(ledger, processor, output).exit());
        assertTrue(Files.readString(output).contains("'=1+1,LEDGER_ONLY"));
    }

    @Test
    void rejectsUsingAnInputAsTheReport() throws Exception {
        var input = file("ledger.csv", "reference,amount,currency\nA,1,BRL\n");

        var result = run(input, input, input);

        assertEquals(2, result.exit());
        assertTrue(result.error().contains("diferente"));
    }

    private Path file(String filename, String content) throws Exception {
        return Files.writeString(dir.resolve(filename), content);
    }

    private Result run(Path ledger, Path processor, Path output) {
        var stderr = new StringWriter();
        int status = new CommandLine(new ReconcileCommand())
                .setOut(new PrintWriter(new StringWriter()))
                .setErr(new PrintWriter(stderr))
                .execute("--ledger", ledger.toString(), "--processor", processor.toString(), "--output", output.toString());
        return new Result(status, stderr.toString());
    }

    private record Result(int exit, String error) {
    }
}
