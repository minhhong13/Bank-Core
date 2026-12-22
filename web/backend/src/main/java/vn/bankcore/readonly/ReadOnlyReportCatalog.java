package vn.bankcore.readonly;

import java.util.Map;
import java.util.Set;

/** Only implemented, branch-scoped sources can be granted by a signed mapping. */
final class ReadOnlyReportCatalog {
    static final Set<String> ORIGINAL = Set.of("transactions-by-day", "transactions-by-branch");
    static final Map<String, String> DECISIONS = Map.of(
            "customers", "CUSTOMER_MANAGING_BRANCH",
            "customers-by-branch", "CUSTOMER_MANAGING_BRANCH",
            "transactions", "TRANSACTION_RECORDED_BRANCH",
            "transactions-by-type", "TRANSACTION_RECORDED_BRANCH_GROSS_INCLUDING_REVERSALS_NO_CURRENCY_CONVERSION",
            "transactions-by-status", "TRANSACTION_RECORDED_BRANCH_GROSS_INCLUDING_REVERSALS_NO_CURRENCY_CONVERSION",
            "account-statement", "STATEMENT_CURRENT_ACCOUNT_BRANCH_INCLUDING_INTERNAL",
            "end-of-day-balances", "EOD_STORED_SNAPSHOT_CURRENT_ACCOUNT_BRANCH_INCLUDING_INTERNAL");
    static final Set<String> SUPPORTED = java.util.stream.Stream.concat(ORIGINAL.stream(), DECISIONS.keySet().stream())
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    private ReadOnlyReportCatalog() {}

    static boolean validDecisions(Set<String> reports, Map<String, String> decisions) {
        if (reports == null || !SUPPORTED.containsAll(reports)) return false;
        for (String report : reports) {
            if (DECISIONS.containsKey(report) && (decisions == null || !DECISIONS.get(report).equals(decisions.get(report)))) return false;
        }
        return decisions == null || decisions.entrySet().stream()
                .allMatch(e -> reports.contains(e.getKey()) && DECISIONS.containsKey(e.getKey())
                        && DECISIONS.get(e.getKey()).equals(e.getValue()));
    }
}
