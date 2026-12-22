package vn.bankcore.readonly;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.bankcore.readapi.service.ReadApiException;

/** Server-controlled grants for the separately authenticated, read-only report API. */
public final class ReadOnlyReportPolicy implements ReadOnlyScopeResolver {
    private static final Logger LOG = LoggerFactory.getLogger(ReadOnlyReportPolicy.class);
    static final int MAX_BRANCHES = 10_000;
    static final Set<String> SUPPORTED_REPORTS = ReadOnlyReportCatalog.SUPPORTED;
    static final String CONTEXT_DECISION = "EXPLICIT_BRANCH_SCOPE_FOR_V_TONG_HOP_NGAY";
    static final String BRANCH_AGGREGATION_DECISION = "SUM_ALL_VIEW_GROUPS_INCLUDING_REVERSALS";
    private final String issuer;
    private final Map<String, Grant> grants;

    public record Grant(String subject, String role, Set<Long> branchIds, Set<String> reports) {}
    record Document(String approvalReference, String issuer, String contextDecision, String branchAggregationDecision,
            Map<String, String> reportDecisions, List<Grant> subjects) {}
    public record Scope(Set<Long> branchIds) {
        public Scope {
            if (branchIds == null || branchIds.isEmpty() || branchIds.size() > MAX_BRANCHES
                    || branchIds.stream().anyMatch(id -> id == null || id <= 0 || id > 9_999_999_999L)) throw forbidden();
            branchIds = Set.copyOf(branchIds);
        }
    }
    public record Session(String subject, String role, Set<Long> branchIds, Set<String> reports) {}

    private ReadOnlyReportPolicy(String issuer, Map<String, Grant> grants) {
        this.issuer = issuer;
        this.grants = Map.copyOf(grants);
    }

    /** Identity can be verified before any data-access grants have been provisioned. */
    static ReadOnlyReportPolicy denyAll() { return new ReadOnlyReportPolicy(null, Map.of()); }

    static ReadOnlyReportPolicy load(InputStream input, ObjectMapper mapper, String expectedIssuer) throws IOException {
        JsonNode root = mapper.reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(input);
        if (root == null || !root.path("approvalReference").isTextual() || !root.path("issuer").isTextual()
                || !root.path("contextDecision").isTextual() || !root.path("subjects").isArray()
                || (root.has("branchAggregationDecision") && !root.path("branchAggregationDecision").isTextual())) {
            throw new IllegalArgumentException("Invalid read-only report policy.");
        }
        for (JsonNode subject : root.path("subjects")) {
            JsonNode branches = subject.path("branchIds");
            JsonNode reports = subject.path("reports");
            if (!subject.path("subject").isTextual() || !subject.path("role").isTextual()
                    || !branches.isArray() || !reports.isArray()) {
                throw new IllegalArgumentException("Invalid read-only report policy.");
            }
            for (JsonNode branch : branches) {
                if (!branch.isIntegralNumber() || !branch.canConvertToLong()) {
                    throw new IllegalArgumentException("Invalid read-only report policy.");
                }
            }
            for (JsonNode report : reports) {
                if (!report.isTextual()) throw new IllegalArgumentException("Invalid read-only report policy.");
            }
        }
        Document document = mapper.readerFor(Document.class).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(root);
        if (document == null || document.approvalReference() == null || document.approvalReference().isBlank()
                || expectedIssuer == null || expectedIssuer.isBlank() || !expectedIssuer.equals(document.issuer())
                || !CONTEXT_DECISION.equals(document.contextDecision()) || document.subjects() == null
                || document.subjects().isEmpty()) throw new IllegalArgumentException("Invalid read-only report policy.");
        Map<String, Grant> grants = new HashMap<>();
        for (Grant grant : document.subjects()) {
            if (grant == null || grant.subject() == null || grant.subject().isBlank()
                    || !grant.subject().equals(grant.subject().trim()) || grant.subject().length() > 256
                    || !"KIEM_TOAN_VIEN".equals(grant.role()) || grant.branchIds() == null
                    || grant.branchIds().isEmpty() || grant.branchIds().size() > MAX_BRANCHES
                    || grant.branchIds().stream().anyMatch(id -> id == null || id <= 0 || id > 9_999_999_999L)
                    || grant.reports() == null || grant.reports().isEmpty()
                    || !SUPPORTED_REPORTS.containsAll(grant.reports())
                    || !ReadOnlyReportCatalog.validDecisions(grant.reports(), document.reportDecisions())
                    // Branch totals sum all view groups, including reversed transactions and reversal rows.
                    || (grant.reports().contains("transactions-by-branch")
                        && !BRANCH_AGGREGATION_DECISION.equals(document.branchAggregationDecision()))
                    || grants.putIfAbsent(grant.subject(), new Grant(grant.subject(), grant.role(),
                            Set.copyOf(grant.branchIds()), Set.copyOf(grant.reports()))) != null) {
                throw new IllegalArgumentException("Invalid read-only report policy.");
            }
        }
        return new ReadOnlyReportPolicy(document.issuer(), grants);
    }

    /** A requested branch only narrows a server-provisioned scope. Null never means all branches. */
    @Override public Scope authorize(ReadOnlyActor actor, String report, String branch) {
        Grant grant = requireGrant(actor);
        if (!grant.reports().contains(report)) throw denied("REPORT_NOT_GRANTED");
        if (branch == null) return new Scope(grant.branchIds());
        if (!branch.matches("[0-9]{1,10}")) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Mã chi nhánh không hợp lệ.");
        }
        long id = Long.parseLong(branch);
        if (!grant.branchIds().contains(id)) throw denied("BRANCH_NOT_GRANTED");
        return new Scope(Set.of(id));
    }

    @Override public Session session(ReadOnlyActor actor) {
        Grant grant = requireGrant(actor);
        return new Session(grant.subject(), grant.role(), grant.branchIds(), grant.reports());
    }

    private Grant requireGrant(ReadOnlyActor actor) {
        if (actor == null || issuer == null || !issuer.equals(actor.issuer())
                || !actor.roles().contains("KIEM_TOAN_VIEN")) throw denied("IDENTITY_OR_ROLE_NOT_ALLOWED");
        Grant grant = grants.get(actor.subject());
        if (grant == null || !actor.roles().contains(grant.role())) throw denied("SUBJECT_OR_ROLE_NOT_GRANTED");
        return grant;
    }

    // Fixed reason codes only. Never log subjects, tokens, branch IDs or requested report values.
    private static ReadApiException denied(String reason) {
        LOG.debug("Read-only authorization denied reason={}", reason);
        return forbidden();
    }

    private static ReadApiException forbidden() {
        return new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập báo cáo này.");
    }
}
