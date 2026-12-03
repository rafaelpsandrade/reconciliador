package dev.rafael.reconcile;

import dev.rafael.reconcile.Reconciliation.Entry;
import dev.rafael.reconcile.Reconciliation.Row;
import java.io.IOException;
import java.io.PushbackReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.DuplicateHeaderMode;

final class ReconciliationCsv {

    private static final Set<String> HEADERS = Set.of("reference", "amount", "currency");
    private static final Pattern DECIMAL = Pattern.compile("-?\\d{1,15}(?:\\.\\d{1,4})?");
    private static final CSVFormat INPUT = CSVFormat.RFC4180.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW)
            .setTrim(true)
            .get();
    private static final CSVFormat OUTPUT = CSVFormat.RFC4180.builder()
            .setHeader("reference", "status", "ledger_amount", "ledger_currency",
                    "processor_amount", "processor_currency")
            .get();

    private ReconciliationCsv() {
    }

    static Map<String, Entry> read(Path source) throws IOException {
        try (var reader = new PushbackReader(Files.newBufferedReader(source, StandardCharsets.UTF_8))) {
            int first = reader.read();
            if (first != -1 && first != '\uFEFF') {
                reader.unread(first);
            }
            try (var parser = CSVParser.builder().setReader(reader).setFormat(INPUT).get()) {
                if (!Set.copyOf(parser.getHeaderNames()).equals(HEADERS)) {
                    throw new IllegalArgumentException("o cabeçalho deve conter reference, amount e currency.");
                }
                var entries = new HashMap<String, Entry>();
                for (var row : parser) {
                    try {
                        if (!row.isConsistent()) {
                            throw new IllegalArgumentException("quantidade inválida de colunas.");
                        }
                        String reference = row.get("reference");
                        if (reference.isBlank() || reference.length() > 120
                                || reference.codePoints().anyMatch(Character::isISOControl)) {
                            throw new IllegalArgumentException("referência inválida.");
                        }
                        var entry = money(row.get("amount"), row.get("currency"));
                        if (entries.putIfAbsent(reference, entry) != null) {
                            throw new IllegalArgumentException("referência duplicada: " + reference);
                        }
                    } catch (IllegalArgumentException error) {
                        throw new IllegalArgumentException("registro " + row.getRecordNumber() + ": "
                                + error.getMessage(), error);
                    }
                }
                return entries;
            }
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException(source + ": " + error.getMessage(), error);
        } catch (UncheckedIOException error) {
            throw new IOException(source + ": leitura CSV inválida.", error.getCause());
        }
    }

    private static Entry money(String amount, String code) {
        if (!DECIMAL.matcher(amount).matches()) {
            throw new IllegalArgumentException("valor inválido. Use ponto como separador decimal.");
        }
        Currency currency;
        try {
            currency = Currency.getInstance(code.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("moeda ISO 4217 inválida.", error);
        }
        int scale = currency.getDefaultFractionDigits();
        if (scale < 0) {
            throw new IllegalArgumentException("moeda sem unidade fracionária definida.");
        }
        try {
            return new Entry(new BigDecimal(amount).setScale(scale, RoundingMode.UNNECESSARY), currency);
        } catch (ArithmeticException error) {
            throw new IllegalArgumentException("valor com precisão excessiva para " + code + ".", error);
        }
    }

    static void write(Path destination, List<Row> rows) throws IOException {
        var absolute = destination.toAbsolutePath().normalize();
        if (Files.exists(absolute) && !Files.isRegularFile(absolute)) {
            throw new IOException("O caminho do relatório precisa apontar para um arquivo: " + destination);
        }
        var temporary = Files.createTempFile(absolute.getParent(), ".reconcile-", ".csv");
        try {
            try (var printer = OUTPUT.print(temporary, StandardCharsets.UTF_8)) {
                for (var row : rows) {
                    printer.printRecord(csvText(row.reference()), row.status(), amount(row.ledger()),
                            currency(row.ledger()), amount(row.processor()), currency(row.processor()));
                }
            }
            try {
                Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (FileSystemException atomicFailure) {
                try {
                    Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException fallbackFailure) {
                    fallbackFailure.addSuppressed(atomicFailure);
                    throw fallbackFailure;
                }
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String csvText(String value) {
        return "=+-@".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
    }

    private static String amount(Entry entry) {
        return entry == null ? "" : entry.amount().toPlainString();
    }

    private static String currency(Entry entry) {
        return entry == null ? "" : entry.currency().getCurrencyCode();
    }
}
