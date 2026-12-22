package vn.bankcore.readonly;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Converts a review draft only. It cannot approve or activate grants. */
final class BranchScopeCsv {
    private static final List<String> HEADER = List.of("issuer", "sub", "employee_id", "cn_id", "role", "allowed_report_codes");
    private record Entry(String employee, String role, Set<String> reports, Set<Long> branches) {}

    static ObjectNode draft(String csv, String issuer, ObjectMapper json) {
        List<List<String>> rows = parse(csv.startsWith("\uFEFF") ? csv.substring(1) : csv);
        if (issuer == null || issuer.isBlank() || issuer.length() > 2048 || !issuer.equals(issuer.trim())
                || issuer.chars().anyMatch(Character::isISOControl)
                || rows.isEmpty() || !rows.getFirst().equals(HEADER)) throw ApprovedBranchMapping.invalid();
        Map<String, Entry> entries = new LinkedHashMap<>();
        Map<String, String> employees = new LinkedHashMap<>();
        for (List<String> row : rows.subList(1, rows.size())) {
            if (row.size() != HEADER.size() || row.stream().anyMatch(v -> v.isBlank() || !v.equals(v.trim())
                    || v.chars().anyMatch(Character::isISOControl))
                    || !issuer.equals(row.get(0))) throw ApprovedBranchMapping.invalid();
            String sub = row.get(1), employee = row.get(2), role = row.get(4);
            if (!row.get(3).matches("[1-9][0-9]{0,9}") || !"KIEM_TOAN_VIEN".equals(role)
                    || sub.length() > 256 || employee.length() > 128
                    || (employees.containsKey(employee) && !employees.get(employee).equals(sub))) {
                throw ApprovedBranchMapping.invalid();
            }
            employees.put(employee, sub);
            long branch = Long.parseLong(row.get(3));
            Set<String> reports = new LinkedHashSet<>(List.of(row.get(5).split("\\|", -1)));
            if (reports.isEmpty() || reports.size() != row.get(5).split("\\|", -1).length
                    || !ReadOnlyReportCatalog.ORIGINAL.containsAll(reports)) throw ApprovedBranchMapping.invalid();
            Entry entry = entries.computeIfAbsent(sub, ignored -> new Entry(employee, role, reports, new LinkedHashSet<>()));
            if (!entry.employee.equals(employee) || !entry.role.equals(role) || !entry.reports.equals(reports)
                    || !entry.branches.add(branch) || entry.branches.size() > ReadOnlyReportPolicy.MAX_BRANCHES) throw ApprovedBranchMapping.invalid();
        }
        if (entries.isEmpty() || entries.size() > 10000) throw ApprovedBranchMapping.invalid();
        ObjectNode result = json.createObjectNode();
        result.put("schemaVersion", 1).put("issuer", issuer).put("approvalReference", "")
                .put("approvedBy", "").put("validFrom", "").put("expiresAt", "").put("contextDecision", "");
        var subjects = result.putArray("subjects");
        entries.forEach((sub, entry) -> {
            var subject = subjects.addObject().put("sub", sub).put("employeeId", entry.employee).put("role", entry.role);
            var branches = subject.putArray("branchIds");
            entry.branches.forEach(branches::add);
            var reports = subject.putArray("reports");
            entry.reports.forEach(reports::add);
        });
        return result;
    }

    // RFC 4180 quoting, including escaped quotes and CRLF inside quoted fields.
    private static List<List<String>> parse(String input) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false, closed = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < input.length() && input.charAt(i + 1) == '"') { field.append('"'); i++; }
                    else { quoted = false; closed = true; }
                } else field.append(c);
            } else if (c == '"' && field.isEmpty() && !closed) {
                quoted = true;
            } else if (c == ',' || c == '\n' || c == '\r') {
                row.add(field.toString());
                field.setLength(0);
                closed = false;
                if (c != ',') {
                    rows.add(row);
                    row = new ArrayList<>();
                    if (c == '\r' && i + 1 < input.length() && input.charAt(i + 1) == '\n') i++;
                }
            } else {
                if (closed || c == '"') throw ApprovedBranchMapping.invalid();
                field.append(c);
            }
        }
        if (quoted) throw ApprovedBranchMapping.invalid();
        if (!row.isEmpty() || !field.isEmpty() || closed) { row.add(field.toString()); rows.add(row); }
        return rows;
    }
}
