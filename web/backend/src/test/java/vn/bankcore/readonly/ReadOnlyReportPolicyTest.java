package vn.bankcore.readonly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.junit.jupiter.api.Test;
import vn.bankcore.readapi.service.ReadApiException;

class ReadOnlyReportPolicyTest {
    private static final String ISSUER = "https://identity.example.invalid";
    private static final ReadOnlyActor AUDITOR = new ReadOnlyActor(ISSUER, "fixture-auditor", Set.of("KIEM_TOAN_VIEN"));
    @Test void multipleBranchesAreServerGrantedAndEmptyOrWrongRolesAreRejected() throws Exception {
        String policy = """
                {"approvalReference":"TEST-ONLY", "issuer":"https://identity.example.invalid",
                 "contextDecision":"EXPLICIT_BRANCH_SCOPE_FOR_V_TONG_HOP_NGAY",
                 "subjects":[{"subject":"fixture-auditor", "role":"KIEM_TOAN_VIEN",
                 "branchIds":%s, "reports":["transactions-by-day"]}]}
                """;
        var mapper = new ObjectMapper();
        String issuer = "https://identity.example.invalid";
        var approved = ReadOnlyReportPolicy.load(new ByteArrayInputStream(policy.formatted("[7,9]")
                .getBytes(StandardCharsets.UTF_8)), mapper, issuer);
        assertEquals(Set.of(7L, 9L), approved.authorize(AUDITOR, "transactions-by-day", null).branchIds());
        assertEquals(Set.of(9L), approved.authorize(AUDITOR, "transactions-by-day", "9").branchIds());
        assertEquals(403, assertThrows(ReadApiException.class,
                () -> approved.authorize(AUDITOR, "transactions-by-day", "8")).status());
        assertThrows(IllegalArgumentException.class, () -> ReadOnlyReportPolicy.load(
                new ByteArrayInputStream(policy.formatted("[]").getBytes(StandardCharsets.UTF_8)), mapper, issuer));
        assertThrows(IllegalArgumentException.class, () -> ReadOnlyReportPolicy.load(
                new ByteArrayInputStream(policy.formatted("[7]").replace("KIEM_TOAN_VIEN", "QUAN_TRI")
                        .getBytes(StandardCharsets.UTF_8)), mapper, issuer));
    }

    @Test void branchTotalsRequireAnExplicitAggregationDecision() throws Exception {
        String policy = """
                {"approvalReference":"TEST-ONLY", "issuer":"https://identity.example.invalid", "contextDecision":"EXPLICIT_BRANCH_SCOPE_FOR_V_TONG_HOP_NGAY",
                 %s "subjects":[{"subject":"fixture-auditor", "role":"KIEM_TOAN_VIEN", "branchIds":[7],
                 "reports":["transactions-by-day", "transactions-by-branch"]}]}
                """;
        var mapper = new ObjectMapper();
        assertThrows(IllegalArgumentException.class, () -> ReadOnlyReportPolicy.load(
                new ByteArrayInputStream(policy.formatted("").getBytes(StandardCharsets.UTF_8)), mapper, "https://identity.example.invalid"));
        var approved = ReadOnlyReportPolicy.load(new ByteArrayInputStream(policy.formatted(
                "\"branchAggregationDecision\":\"SUM_ALL_VIEW_GROUPS_INCLUDING_REVERSALS\",")
                .getBytes(StandardCharsets.UTF_8)), mapper, "https://identity.example.invalid");
        assertEquals(Set.of(7L), approved.authorize(AUDITOR, "transactions-by-branch", null).branchIds());
        assertThrows(ReadApiException.class, () -> approved.authorize(AUDITOR, "transactions-by-day", " "));
        assertThrows(ReadApiException.class, () -> approved.authorize(AUDITOR, "transactions-by-day", "9"));
        assertThrows(ReadApiException.class, () -> approved.authorize(new ReadOnlyActor(ISSUER, "other-subject", Set.of("KIEM_TOAN_VIEN")), "transactions-by-day", null));
        assertThrows(ReadApiException.class, () -> new ReadOnlyReportPolicy.Scope(Set.of(0L)));
        assertThrows(IllegalArgumentException.class, () -> ReadOnlyReportPolicy.load(new ByteArrayInputStream(policy.formatted(
                "\"branchAggregationDecision\":\"SUM_ALL_VIEW_GROUPS_INCLUDING_REVERSALS\",").getBytes(StandardCharsets.UTF_8)),
                mapper, "https://other.example.invalid"));
    }

    @Test void identityMustMatchIssuerRoleAndExplicitGrant() throws Exception {
        String document = """
                {"approvalReference":"TEST-ONLY","issuer":"https://identity.example.invalid",
                 "contextDecision":"EXPLICIT_BRANCH_SCOPE_FOR_V_TONG_HOP_NGAY",
                 "subjects":[{"subject":"fixture-auditor","role":"KIEM_TOAN_VIEN",
                   "branchIds":[7],"reports":["transactions-by-day"]}]}
                """;
        var policy = ReadOnlyReportPolicy.load(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)),
                new ObjectMapper(), ISSUER);
        for (ReadOnlyActor actor : Set.of(
                new ReadOnlyActor("https://other.example.invalid", "fixture-auditor", Set.of("KIEM_TOAN_VIEN")),
                new ReadOnlyActor(ISSUER, "fixture-auditor", Set.of("QUAN_TRI_HE_THONG")),
                new ReadOnlyActor(ISSUER, "fixture-auditor", Set.of()),
                new ReadOnlyActor(ISSUER, "unmapped", Set.of("KIEM_TOAN_VIEN")))) {
            assertEquals(403, assertThrows(ReadApiException.class, () -> policy.session(actor)).status());
            assertEquals(403, assertThrows(ReadApiException.class, () -> policy.authorize(actor, "transactions-by-day", null)).status());
        }
        assertEquals(403, assertThrows(ReadApiException.class, () -> ReadOnlyReportPolicy.denyAll().session(AUDITOR)).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> policy.authorize(null, "transactions-by-day", null)).status());
        assertEquals(403, assertThrows(ReadApiException.class, () -> policy.authorize(AUDITOR, "unapproved-report", null)).status());
        assertEquals(401, assertThrows(ReadApiException.class, () -> new ReadOnlyActor(ISSUER, null, Set.of())).status());
        assertEquals(401, assertThrows(ReadApiException.class, () -> new ReadOnlyActor(ISSUER, "fixture", null)).status());
    }

    @Test void malformedBranchIdsAndDuplicatePolicyFieldsAreRejected() {
        String document = """
                {"approvalReference":"TEST-ONLY","issuer":"https://identity.example.invalid",
                 "contextDecision":"EXPLICIT_BRANCH_SCOPE_FOR_V_TONG_HOP_NGAY",
                 "subjects":[{"subject":"fixture-auditor","role":"KIEM_TOAN_VIEN",
                   "branchIds":%s,"reports":["transactions-by-day"]}]}
                """;
        for (String ids : new String[] {"null", "[null]", "[7.9]", "[\"7\"]", "[0]", "[-1]"}) {
            assertThrows(IllegalArgumentException.class, () -> ReadOnlyReportPolicy.load(
                    new ByteArrayInputStream(document.formatted(ids).getBytes(StandardCharsets.UTF_8)), new ObjectMapper(), ISSUER));
        }
        String duplicate = document.formatted("[7]").replace("\"branchIds\":", "\"branchIds\":[9],\"branchIds\":");
        assertThrows(java.io.IOException.class, () -> ReadOnlyReportPolicy.load(
                new ByteArrayInputStream(duplicate.getBytes(StandardCharsets.UTF_8)), new ObjectMapper(), ISSUER));
        String trailing = document.formatted("[7]") + "{}";
        assertThrows(java.io.IOException.class, () -> ReadOnlyReportPolicy.load(
                new ByteArrayInputStream(trailing.getBytes(StandardCharsets.UTF_8)), new ObjectMapper(), ISSUER));
        String wrongSubjectType = document.formatted("[7]").replace("\"fixture-auditor\"", "123");
        assertThrows(IllegalArgumentException.class, () -> ReadOnlyReportPolicy.load(
                new ByteArrayInputStream(wrongSubjectType.getBytes(StandardCharsets.UTF_8)), new ObjectMapper(), ISSUER));
    }
}
