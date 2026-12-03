package dev.rafael.reconcile;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

final class Reconciliation {

    enum Status { MATCH, AMOUNT_MISMATCH, CURRENCY_MISMATCH, LEDGER_ONLY, PROCESSOR_ONLY }

    record Entry(BigDecimal amount, Currency currency) {
    }

    record Row(String reference, Status status, Entry ledger, Entry processor) {
    }

    private Reconciliation() {
    }

    static List<Row> compare(Map<String, Entry> ledger, Map<String, Entry> processor) {
        var references = new TreeSet<>(ledger.keySet());
        references.addAll(processor.keySet());

        return references.stream().map(reference -> {
            var left = ledger.get(reference);
            var right = processor.get(reference);
            return new Row(reference, classify(left, right), left, right);
        }).toList();
    }

    private static Status classify(Entry left, Entry right) {
        if (left == null) {
            return Status.PROCESSOR_ONLY;
        }
        if (right == null) {
            return Status.LEDGER_ONLY;
        }
        if (!left.currency().equals(right.currency())) {
            return Status.CURRENCY_MISMATCH;
        }
        return left.amount().compareTo(right.amount()) == 0 ? Status.MATCH : Status.AMOUNT_MISMATCH;
    }
}
