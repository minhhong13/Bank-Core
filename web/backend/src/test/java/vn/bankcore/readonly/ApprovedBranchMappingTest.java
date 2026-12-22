package vn.bankcore.readonly;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.bankcore.readapi.service.ReadApiException;

class ApprovedBranchMappingTest {
    private static final String ISSUER = "https://identity.example.invalid";
    private static KeyPair keys, other;
    @TempDir Path temp;

    @BeforeAll static void keys() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        other = generator.generateKeyPair();
    }

    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private static RSAPublicKey key() { return (RSAPublicKey) keys.getPublic(); }
    private static ReadOnlyActor actor() { return new ReadOnlyActor(ISSUER, "fixture-auditor", Set.of("KIEM_TOAN_VIEN")); }

    @Test void signedMappingEnforcesIdentityBranchAndReport() throws Exception {
        byte[] mapping = bytes(BranchScopeTestSupport.mapping());
        var verified = ApprovedBranchMapping.verify(mapping, BranchScopeTestSupport.sign(mapping, keys), key(), ISSUER, Clock.systemUTC());
        assertEquals(Set.of(7L, 9L), verified.policy().authorize(actor(), "transactions-by-day", null).branchIds());
        assertEquals(Set.of(9L), verified.policy().authorize(actor(), "transactions-by-day", "9").branchIds());
        assertEquals(403, assertThrows(ReadApiException.class, () -> verified.policy().authorize(actor(), "transactions-by-day", "8")).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> verified.policy().authorize(actor(), "transactions-by-branch", null)).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> verified.policy().session(
                new ReadOnlyActor("https://other.example.invalid", "fixture-auditor", Set.of("KIEM_TOAN_VIEN")))).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> verified.policy().session(
                new ReadOnlyActor(ISSUER, "unmapped", Set.of("KIEM_TOAN_VIEN")))).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> verified.policy().session(
                new ReadOnlyActor(ISSUER, "fixture-auditor", Set.of("QUAN_TRI_VIEN")))).status());
    }

    @Test void rejectsWrongSignerIssuerExpiryAndTampering() throws Exception {
        byte[] mapping = bytes(BranchScopeTestSupport.mapping()), signature = BranchScopeTestSupport.sign(mapping, keys);
        assertThrows(Exception.class, () -> ApprovedBranchMapping.verify(mapping, signature, (RSAPublicKey) other.getPublic(), ISSUER, Clock.systemUTC()));
        assertThrows(Exception.class, () -> ApprovedBranchMapping.verify(mapping, signature, key(), "https://other.example.invalid", Clock.systemUTC()));
        assertThrows(Exception.class, () -> ApprovedBranchMapping.verify(bytes(BranchScopeTestSupport.mapping() + " "), signature, key(), ISSUER, Clock.systemUTC()));
        assertThrows(Exception.class, () -> ApprovedBranchMapping.verify(mapping, signature, key(), ISSUER,
                Clock.fixed(Instant.now().plusSeconds(7200), ZoneOffset.UTC)));
        assertThrows(Exception.class, () -> ApprovedBranchMapping.verify(mapping, signature, key(), ISSUER,
                Clock.fixed(Instant.now().minusSeconds(3600), ZoneOffset.UTC)));
    }

    @Test void rejectsDuplicateAndMalformedSignedMappings() throws Exception {
        String valid = BranchScopeTestSupport.mapping();
        for (String invalid : new String[] {
                valid.replace("[7,9]", "[7,7]"),
                valid.replace("[7,9]", "[null]"),
                valid.replace("[7,9]", "[]"),
                valid.replace("\"employeeId\":\"fixture-employee\"", "\"employeeId\":\"\""),
                valid.replace("\"sub\":\"fixture-auditor\"", "\"sub\":\"fixture-auditor\",\"sub\":\"other\""),
                valid.replace("transactions-by-day", "transactions-by-branch"),
                valid.replace("KIEM_TOAN_VIEN", "QUAN_TRI_VIEN"),
                valid.replace("\"schemaVersion\":1", "\"schemaVersion\":4294967297"),
                valid.replace("\"subjects\":[", "\"unexpected\":true,\"subjects\":["),
                valid + "{}"
        }) {
            byte[] data = bytes(invalid), signature = BranchScopeTestSupport.sign(data, keys);
            assertThrows(Exception.class, () -> ApprovedBranchMapping.verify(data, signature, key(), ISSUER, Clock.systemUTC()));
        }
        String duplicate = valid.replace("}]}", "},{\"sub\":\"other\",\"employeeId\":\"fixture-employee\",\"role\":\"KIEM_TOAN_VIEN\",\"branchIds\":[8],\"reports\":[\"transactions-by-day\"]}]}");
        byte[] data = bytes(duplicate);
        assertThrows(Exception.class, () -> ApprovedBranchMapping.verify(data, BranchScopeTestSupport.sign(data, keys), key(), ISSUER, Clock.systemUTC()));
    }

    // All identities, branch numbers and keys in these tests are synthetic and never provisioned.
    private static com.fasterxml.jackson.databind.node.ObjectNode fullFixture() throws Exception {
        var json = new ObjectMapper();
        var root = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(BranchScopeTestSupport.mapping());
        root.put("schemaVersion", 2).put("scopeMode", "ALL_APPROVED_BRANCHES")
                .put("branchAggregationDecision", "SUM_ALL_VIEW_GROUPS_INCLUDING_REVERSALS");
        root.putArray("approvedBranchIds").add(7).add(9);
        root.putArray("approvedReports").add("transactions-by-day").add("transactions-by-branch");
        var subject = (com.fasterxml.jackson.databind.node.ObjectNode) root.path("subjects").get(0);
        subject.remove("branchIds");
        subject.remove("reports");
        return root;
    }

    private static ApprovedBranchMapping.Verified verifyFixture(com.fasterxml.jackson.databind.JsonNode root) throws Exception {
        byte[] data = new ObjectMapper().writeValueAsBytes(root);
        return ApprovedBranchMapping.verify(data, BranchScopeTestSupport.sign(data, keys), key(), ISSUER, Clock.systemUTC());
    }

    @Test void approvedFullSnapshotStillRequiresNamedSubjectRoleBranchAndReport() throws Exception {
        var policy = verifyFixture(fullFixture()).policy();
        assertEquals(Set.of(7L, 9L), policy.authorize(actor(), "transactions-by-branch", null).branchIds());
        assertEquals(Set.of(9L), policy.authorize(actor(), "transactions-by-day", "9").branchIds());
        assertEquals(403, assertThrows(ReadApiException.class, () -> policy.authorize(actor(), "transactions-by-day", "8")).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> policy.authorize(actor(), "unknown", null)).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> policy.session(
                new ReadOnlyActor(ISSUER, "unmapped", Set.of("KIEM_TOAN_VIEN")))).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> policy.session(
                new ReadOnlyActor(ISSUER, "fixture-auditor", Set.of("QUAN_TRI")))).status());
    }

    @Test void rejectsIncompleteOrAmbiguousFullSnapshots() throws Exception {
        var missingScope = fullFixture(); missingScope.remove("approvedBranchIds");
        var duplicate = fullFixture(); duplicate.withArray("approvedBranchIds").add(7);
        var wildcard = fullFixture(); wildcard.put("scopeMode", "ALL");
        var unknownReport = fullFixture(); unknownReport.withArray("approvedReports").add("unknown");
        var noDecision = fullFixture(); noDecision.remove("branchAggregationDecision");
        var override = fullFixture(); ((com.fasterxml.jackson.databind.node.ObjectNode) override.path("subjects").get(0)).putArray("branchIds").add(1);
        var noSubjects = fullFixture(); noSubjects.putArray("subjects");
        for (var invalid : new com.fasterxml.jackson.databind.JsonNode[] {missingScope, duplicate, wildcard, unknownReport, noDecision, override, noSubjects}) {
            assertThrows(Exception.class, () -> verifyFixture(invalid));
        }
    }

    private static com.fasterxml.jackson.databind.node.ObjectNode scopedFixture() throws Exception {
        var root = fullFixture();
        root.put("schemaVersion", 3);
        var reports = root.withArray("approvedReports");
        var decisions = root.putObject("reportDecisions");
        ReadOnlyReportCatalog.DECISIONS.forEach((report, decision) -> {
            reports.add(report);
            decisions.put(report, decision);
        });
        return root;
    }

    @Test void signedScopedReportsRequireExactDecisionsAndKeepBranchRestrictions() throws Exception {
        var policy = verifyFixture(scopedFixture()).policy();
        assertEquals(Set.of(7L, 9L), policy.authorize(actor(), "customers", null).branchIds());
        assertEquals(403, assertThrows(ReadApiException.class, () -> policy.authorize(actor(), "customers", "8")).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> policy.authorize(actor(), "accounts", null)).status());
        var missing = scopedFixture(); missing.withObject("reportDecisions").remove("customers");
        var wrong = scopedFixture(); wrong.withObject("reportDecisions").put("customers", "OTHER");
        var unsupported = scopedFixture(); unsupported.withArray("approvedReports").add("accounts");
        var extra = scopedFixture(); extra.withObject("reportDecisions").put("accounts", "OTHER");
        var oldVersion = scopedFixture(); oldVersion.put("schemaVersion", 2); oldVersion.remove("reportDecisions");
        for (var invalid : List.of(missing, wrong, unsupported, extra, oldVersion)) {
            assertThrows(Exception.class, () -> verifyFixture(invalid));
        }
    }

    @Test void fullSnapshotSupportsMoreThanOneOracleInClause() throws Exception {
        var root = fullFixture();
        var branches = root.putArray("approvedBranchIds");
        for (int i = 1; i <= 1001; i++) branches.add(i);
        var scope = verifyFixture(root).policy().authorize(actor(), "transactions-by-day", null);
        assertEquals(1001, scope.branchIds().size());
        var predicate = ScopedTransactionReportRepository.scopePredicate(scope.branchIds());
        assertEquals(" WHERE (v.cn_id IN (:scope0) OR v.cn_id IN (:scope1)) ", predicate.sql());
        assertEquals(1000, ((java.util.List<?>) predicate.parameters().getValue("scope0")).size());
        assertEquals(1, ((java.util.List<?>) predicate.parameters().getValue("scope1")).size());
    }

    @Test void fullSnapshotUsesTheSameAuditedActivationAndRevocationPath() throws Exception {
        Path bundle = temp.resolve("full-active.json"), audit = temp.resolve("full-audit.jsonl"), lock = temp.resolve("full-active.json.lock");
        byte[] data = new ObjectMapper().writeValueAsBytes(fullFixture());
        byte[] signature = BranchScopeTestSupport.sign(data, keys);
        var resolver = new ApprovedBranchScopeResolver(bundle, key(), ISSUER, Clock.systemUTC());
        assertEquals(403, assertThrows(ReadApiException.class, () -> resolver.session(actor())).status());
        BranchScopeCli.activate(data, signature, key(), ISSUER, bundle, audit, lock);
        assertEquals(Set.of(7L, 9L), resolver.session(actor()).branchIds());
        assertTrue(Files.readString(audit).contains("ACTIVATED"));
        Files.writeString(bundle, "{}");
        assertEquals(403, assertThrows(ReadApiException.class, () -> resolver.session(actor())).status());
    }

    @Test void replacedExpiredAndRemovedTestBundlesFailClosed() throws Exception {
        // Ephemeral test keys and identities stay in the JUnit temporary directory.
        Path bundle = temp.resolve("scope-test.json");
        byte[] original = bytes(BranchScopeTestSupport.mapping());
        Files.write(bundle, ApprovedBranchMapping.bundle(original, BranchScopeTestSupport.sign(original, keys)));
        var resolver = new ApprovedBranchScopeResolver(bundle, key(), ISSUER, Clock.systemUTC());
        assertEquals(Set.of(7L, 9L), resolver.session(actor()).branchIds());

        byte[] replacement = bytes(new String(original, StandardCharsets.UTF_8).replace("fixture-auditor", "fixture-replacement"));
        Files.write(bundle, ApprovedBranchMapping.bundle(replacement, BranchScopeTestSupport.sign(replacement, keys)));
        assertEquals(403, assertThrows(ReadApiException.class, () -> resolver.session(actor())).status());

        var expired = new ApprovedBranchScopeResolver(bundle, key(), ISSUER,
                Clock.fixed(Instant.now().plusSeconds(7200), ZoneOffset.UTC));
        var replacementActor = new ReadOnlyActor(ISSUER, "fixture-replacement", Set.of("KIEM_TOAN_VIEN"));
        assertEquals(403, assertThrows(ReadApiException.class, () -> expired.session(replacementActor)).status());
        Files.delete(bundle);
        assertEquals(403, assertThrows(ReadApiException.class, () -> resolver.session(replacementActor)).status());
    }

    @Test void csvOnlyPreparesUnsignedDraftAndRejectsConflicts() {
        String header = "issuer,sub,employee_id,cn_id,role,allowed_report_codes\r\n";
        String row = ISSUER + ",fixture-auditor,fixture-employee,7,KIEM_TOAN_VIEN,transactions-by-day\r\n";
        var json = new ObjectMapper();
        var draft = BranchScopeCsv.draft(header + row + row.replace(",7,", ",9,"), ISSUER, json);
        assertEquals("", draft.path("approvalReference").asText());
        assertEquals(2, draft.path("subjects").get(0).path("branchIds").size());
        assertThrows(IllegalArgumentException.class, () -> BranchScopeCsv.draft(header + row + row, ISSUER, json));
        assertThrows(IllegalArgumentException.class, () -> BranchScopeCsv.draft(header + row + row.replace(",7,", ",9,")
                .replace("transactions-by-day", "transactions-by-branch"), ISSUER, json));
        assertThrows(IllegalArgumentException.class, () -> BranchScopeCsv.draft(header + row, "https://other.example.invalid", json));
        assertThrows(IllegalArgumentException.class, () -> BranchScopeCsv.draft(header, ISSUER, json));
    }

    @Test void activationIsAuditedAndReloadedAndInvalidFilesFailClosed() throws Exception {
        Path bundle = temp.resolve("active.json"), audit = temp.resolve("audit.jsonl"), lock = temp.resolve("active.json.lock");
        var resolver = new ApprovedBranchScopeResolver(bundle, key(), ISSUER, Clock.systemUTC());
        assertEquals(403, assertThrows(ReadApiException.class, () -> resolver.session(actor())).status());
        byte[] mapping = bytes(BranchScopeTestSupport.mapping()), signature = BranchScopeTestSupport.sign(mapping, keys);
        BranchScopeCli.activate(mapping, signature, key(), ISSUER, bundle, audit, lock);
        assertEquals(Set.of(7L, 9L), resolver.session(actor()).branchIds());
        String log = Files.readString(audit);
        assertTrue(log.contains("PREPARED") && log.contains("ACTIVATED"));
        assertFalse(log.contains("fixture-auditor"));
        byte[] before = Files.readAllBytes(bundle);
        assertThrows(Exception.class, () -> BranchScopeCli.activate(mapping, new byte[256], key(), ISSUER, bundle, audit, lock));
        assertArrayEquals(before, Files.readAllBytes(bundle));
        assertTrue(Files.readString(audit).contains("REJECTED_OR_INCOMPLETE"));
        Files.writeString(bundle, "{}");
        assertEquals(403, assertThrows(ReadApiException.class, () -> resolver.session(actor())).status());
    }

    @Test void auditFailureDoesNotActivate() throws Exception {
        Path bundle = temp.resolve("active.json"), audit = temp.resolve("missing").resolve("audit.jsonl");
        byte[] mapping = bytes(BranchScopeTestSupport.mapping());
        assertThrows(Exception.class, () -> BranchScopeCli.activate(mapping, BranchScopeTestSupport.sign(mapping, keys),
                key(), ISSUER, bundle, audit, temp.resolve("active.json.lock")));
        assertFalse(Files.exists(bundle));
    }

    @Test void activationAuditFailureRestoresPreviousBundleOrRemovesNewBundle() throws Exception {
        byte[] mapping = bytes(BranchScopeTestSupport.mapping());
        byte[] signature = BranchScopeTestSupport.sign(mapping, keys);
        Path bundle = temp.resolve("active.json"), audit = temp.resolve("audit.jsonl"), lock = temp.resolve("active.json.lock");
        byte[] previous = bytes("previous-test-bundle");
        Files.write(bundle, previous);
        var events = new java.util.ArrayList<String>();
        BranchScopeCli.AuditWriter failing = (path, event, oldHash, newHash, reference) -> {
            events.add(event);
            if (event.equals("ACTIVATED")) throw new java.io.IOException("test audit failure");
        };
        assertThrows(java.io.IOException.class, () -> BranchScopeCli.activate(mapping, signature, key(), ISSUER,
                bundle, audit, lock, failing));
        assertArrayEquals(previous, Files.readAllBytes(bundle));
        assertEquals(java.util.List.of("PREPARED", "ACTIVATED", "ROLLED_BACK"), events);
        Files.delete(bundle);
        events.clear();
        assertThrows(java.io.IOException.class, () -> BranchScopeCli.activate(mapping, signature, key(), ISSUER,
                bundle, audit, lock, failing));
        assertFalse(Files.exists(bundle));
        assertEquals(java.util.List.of("PREPARED", "ACTIVATED", "ROLLED_BACK"), events);
    }

    @Test void conflictingExternalChangeRetainsRecoveryCopyAndDoesNotOverwriteIt() throws Exception {
        byte[] mapping = bytes(BranchScopeTestSupport.mapping());
        byte[] signature = BranchScopeTestSupport.sign(mapping, keys);
        Path bundle = temp.resolve("active.json"), audit = temp.resolve("audit.jsonl"), lock = temp.resolve("active.json.lock");
        byte[] previous = bytes("previous-test-bundle");
        Files.write(bundle, previous);
        BranchScopeCli.AuditWriter conflicting = (path, event, oldHash, newHash, reference) -> {
            if (event.equals("ACTIVATED")) {
                Files.writeString(bundle, "external-test-change");
                throw new java.io.IOException("test audit failure");
            }
        };
        assertThrows(BranchScopeCli.RollbackFailure.class, () -> BranchScopeCli.activate(mapping, signature, key(), ISSUER,
                bundle, audit, lock, conflicting));
        assertEquals("external-test-change", Files.readString(bundle));
        try (var paths = Files.list(temp)) {
            var recovery = paths.filter(p -> p.getFileName().toString().startsWith(".scope-")).toList();
            assertEquals(1, recovery.size());
            assertArrayEquals(previous, Files.readAllBytes(recovery.getFirst()));
        }
    }

    @Test void publicKeyFingerprintMustMatch() throws Exception {
        Path pem = temp.resolve("public.pem");
        Files.writeString(pem, "-----BEGIN PUBLIC KEY-----\n" + java.util.Base64.getEncoder().encodeToString(keys.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----\n");
        assertEquals(key(), ApprovedBranchMapping.trustKey(pem, ApprovedBranchMapping.sha256(key().getEncoded())));
        assertThrows(IllegalArgumentException.class, () -> ApprovedBranchMapping.trustKey(pem, "0".repeat(64)));
    }
}
