package vn.bankcore.readonly;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

/** Validates the exact signed mapping bytes against an independently provisioned trust anchor. */
final class ApprovedBranchMapping {
    static final int MAX_BYTES = 2_097_152;
    static final int MAX_MAPPING_BYTES = 1_048_576;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Set<String> ROOT = Set.of("schemaVersion", "issuer", "approvalReference", "approvedBy",
            "validFrom", "expiresAt", "contextDecision", "branchAggregationDecision", "subjects");
    private static final Set<String> SUBJECT = Set.of("sub", "employeeId", "role", "branchIds", "reports");
    private static final Set<String> FULL_ROOT = Set.of("schemaVersion", "issuer", "approvalReference", "approvedBy",
            "validFrom", "expiresAt", "contextDecision", "branchAggregationDecision", "subjects", "scopeMode",
            "approvedBranchIds", "approvedReports");
    private static final Set<String> FULL_SUBJECT = Set.of("sub", "employeeId", "role");
    private static final Set<String> DECISION_ROOT = Set.of("schemaVersion", "issuer", "approvalReference", "approvedBy",
            "validFrom", "expiresAt", "contextDecision", "branchAggregationDecision", "subjects", "scopeMode",
            "approvedBranchIds", "approvedReports", "reportDecisions");
    private static final int MAX_EXPANDED_GRANTS = 100_000;

    private ApprovedBranchMapping() {}

    record Verified(ReadOnlyReportPolicy policy, String approvalReference) {}

    static byte[] read(Path path) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_BYTES) throw invalid();
        try (var in = Files.newInputStream(path)) {
            byte[] bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw invalid();
            return bytes;
        }
    }

    static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    static RSAPublicKey trustKey(Path path, String fingerprint) {
        if (!path.isAbsolute() || fingerprint == null || !fingerprint.matches("[0-9a-fA-F]{64}")) throw invalid();
        RSAPublicKey key = ReadOnlyReportConfiguration.loadPublicKey(path.toString());
        if (!MessageDigest.isEqual(sha256(key.getEncoded()).getBytes(StandardCharsets.US_ASCII),
                fingerprint.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII))) throw invalid();
        return key;
    }

    static byte[] bundle(byte[] mapping, byte[] signature) throws IOException {
        ObjectNode bundle = JSON.createObjectNode();
        bundle.put("mapping", Base64.getEncoder().encodeToString(mapping));
        bundle.put("signature", Base64.getEncoder().encodeToString(signature));
        return JSON.writeValueAsBytes(bundle);
    }

    static Verified verifyBundle(byte[] bytes, RSAPublicKey key, String issuer, Clock clock) throws Exception {
        JsonNode bundle = JSON.readTree(bytes);
        fields(bundle, Set.of("mapping", "signature"));
        byte[] mapping = Base64.getDecoder().decode(text(bundle, "mapping", MAX_BYTES));
        byte[] signature = Base64.getDecoder().decode(text(bundle, "signature", 2048));
        return verify(mapping, signature, key, issuer, clock);
    }

    static Verified verify(byte[] mapping, byte[] signature, RSAPublicKey key, String issuer, Clock clock) throws Exception {
        if (mapping.length > MAX_MAPPING_BYTES || signature.length > 1024) throw invalid();
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(key);
        verifier.update(mapping);
        if (!verifier.verify(signature)) throw invalid();
        JsonNode root = JSON.readTree(mapping);
        if (root == null || !root.isObject()) throw invalid();
        if (!root.path("schemaVersion").isIntegralNumber() || !root.path("schemaVersion").canConvertToInt()
                || (root.path("schemaVersion").intValue() < 1 || root.path("schemaVersion").intValue() > 3)
                || !text(root, "issuer", 2048).equals(issuer)) throw invalid();
        int version = root.path("schemaVersion").intValue();
        boolean full = version >= 2;
        fields(root, version == 3 ? DECISION_ROOT : full ? FULL_ROOT : ROOT);
        if (full && !"ALL_APPROVED_BRANCHES".equals(text(root, "scopeMode", 64))) throw invalid();
        String reference = text(root, "approvalReference", 256);
        text(root, "approvedBy", 256);
        Instant from = Instant.parse(text(root, "validFrom", 64));
        Instant until = Instant.parse(text(root, "expiresAt", 64));
        Instant now = clock.instant();
        if (from.isAfter(now) || !until.isAfter(now) || !until.isAfter(from)) throw invalid();
        JsonNode subjects = root.path("subjects");
        if (!subjects.isArray() || subjects.isEmpty() || subjects.size() > 10000) throw invalid();
        if (full && (!root.path("approvedBranchIds").isArray()
                || (long) root.path("approvedBranchIds").size() * subjects.size() > MAX_EXPANDED_GRANTS)) throw invalid();
        Set<String> subs = new HashSet<>(), employees = new HashSet<>();
        ObjectNode policy = JSON.createObjectNode();
        policy.put("approvalReference", reference).put("issuer", issuer)
                .put("contextDecision", text(root, "contextDecision", 128));
        if (version == 3) {
            JsonNode decisions = root.path("reportDecisions");
            if (!decisions.isObject()) throw invalid();
            ObjectNode checked = policy.putObject("reportDecisions");
            decisions.fieldNames().forEachRemaining(report -> {
                if (!ReadOnlyReportCatalog.DECISIONS.containsKey(report)) throw invalid();
                checked.put(report, text(decisions, report, 128));
            });
        }
        if (root.has("branchAggregationDecision")) {
            String decision = text(root, "branchAggregationDecision", 128);
            if (!ReadOnlyReportPolicy.BRANCH_AGGREGATION_DECISION.equals(decision)) throw invalid();
            policy.put("branchAggregationDecision", decision);
        }
        ArrayNode grants = policy.putArray("subjects");
        for (JsonNode subject : subjects) {
            fields(subject, full ? FULL_SUBJECT : SUBJECT);
            String sub = text(subject, "sub", 256);
            String employee = text(subject, "employeeId", 128);
            if (!subs.add(sub) || !employees.add(employee)) throw invalid();
            JsonNode branches = full ? root.path("approvedBranchIds") : subject.path("branchIds");
            JsonNode reports = full ? root.path("approvedReports") : subject.path("reports");
            if (!branches.isArray() || branches.size() > ReadOnlyReportPolicy.MAX_BRANCHES || !reports.isArray()) throw invalid();
            Set<Long> branchSet = new HashSet<>();
            for (JsonNode id : branches) {
                if (!id.isIntegralNumber() || !id.canConvertToLong() || !branchSet.add(id.longValue())) throw invalid();
            }
            Set<String> reportSet = new HashSet<>();
            for (JsonNode report : reports) {
                if (!report.isTextual() || !reportSet.add(report.textValue())) throw invalid();
            }
            ObjectNode grant = grants.addObject();
            grant.put("subject", sub).put("role", text(subject, "role", 64));
            grant.set("branchIds", branches);
            grant.set("reports", reports);
        }
        // Reuse the runtime policy validator for role, branch limits and report decisions.
        var validated = ReadOnlyReportPolicy.load(new ByteArrayInputStream(JSON.writeValueAsBytes(policy)), JSON, issuer);
        return new Verified(validated, reference);
    }

    private static String text(JsonNode node, String name, int max) {
        JsonNode value = node.path(name);
        if (!value.isTextual() || value.textValue().isBlank() || value.textValue().length() > max
                || !value.textValue().equals(value.textValue().trim())
                || value.textValue().chars().anyMatch(Character::isISOControl)) throw invalid();
        return value.textValue();
    }

    private static void fields(JsonNode node, Set<String> allowed) {
        if (node == null || !node.isObject()) throw invalid();
        node.fieldNames().forEachRemaining(name -> { if (!allowed.contains(name)) throw invalid(); });
    }

    static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid branch mapping or approval."); }
}
