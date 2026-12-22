package vn.bankcore.readonly;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.bankcore.ops.dto.OpsDtos.ReportPageDto;

/** Isolated HTTP tests using ephemeral keys and a mocked repository, never an Oracle connection. */
@SpringBootTest(properties = {"BANK_READ_ONLY_REPORTS_ENABLED=true", "ORACLE_HOST=", "ORACLE_USERNAME=", "ORACLE_PASSWORD="})
@AutoConfigureMockMvc
class ReadOnlyReportSecurityTest {
    private static final KeyPair KEYS;
    private static final Path KEY_FILE;
    private static final Path POLICY_FILE;
    private static final Path APPROVAL_KEY_FILE;
    private static final String APPROVAL_FINGERPRINT;
    static {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KEYS = generator.generateKeyPair();
            KeyPair approvalKeys = generator.generateKeyPair();
            KEY_FILE = Files.createTempFile("bankcore-test-public-", ".pem");
            POLICY_FILE = Files.createTempFile("bankcore-test-policy-", ".json");
            APPROVAL_KEY_FILE = Files.createTempFile("bankcore-test-approval-", ".pem");
            APPROVAL_FINGERPRINT = ApprovedBranchMapping.sha256(approvalKeys.getPublic().getEncoded());
            Files.writeString(APPROVAL_KEY_FILE, "-----BEGIN PUBLIC KEY-----\n" + Base64.getEncoder().encodeToString(approvalKeys.getPublic().getEncoded())
                    + "\n-----END PUBLIC KEY-----\n");
            Files.writeString(KEY_FILE, "-----BEGIN PUBLIC KEY-----\n" + Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded())
                    + "\n-----END PUBLIC KEY-----\n");
            var json = new com.fasterxml.jackson.databind.ObjectMapper();
            var root = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(BranchScopeTestSupport.mapping());
            root.put("schemaVersion", 3).put("scopeMode", "ALL_APPROVED_BRANCHES");
            root.putArray("approvedBranchIds").add(7);
            var reports = root.putArray("approvedReports").add("transactions-by-day");
            var decisions = root.putObject("reportDecisions");
            ReadOnlyReportCatalog.DECISIONS.forEach((report, decision) -> {
                reports.add(report); decisions.put(report, decision);
            });
            var subject = (com.fasterxml.jackson.databind.node.ObjectNode) root.path("subjects").get(0);
            subject.remove("branchIds"); subject.remove("reports");
            byte[] mapping = json.writeValueAsBytes(root);
            Files.write(POLICY_FILE, ApprovedBranchMapping.bundle(mapping, BranchScopeTestSupport.sign(mapping, approvalKeys)));
        } catch (Exception failure) { throw new ExceptionInInitializerError(failure); }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("BANK_READ_ONLY_PUBLIC_KEY_FILE", () -> KEY_FILE.toString());
        registry.add("BANK_READ_ONLY_POLICY_FILE", () -> POLICY_FILE.toString());
        registry.add("BANK_READ_ONLY_APPROVAL_PUBLIC_KEY_FILE", () -> APPROVAL_KEY_FILE.toString());
        registry.add("BANK_READ_ONLY_APPROVAL_KEY_SHA256", () -> APPROVAL_FINGERPRINT);
        registry.add("BANK_READ_ONLY_ISSUER", () -> "https://identity.example.invalid");
        registry.add("BANK_READ_ONLY_AUDIENCE", () -> "fixture-audience");
        registry.add("BANK_READ_ONLY_ROLES_CLAIM", () -> "bank_roles");
    }

    @AfterAll static void cleanup() throws Exception {
        Files.deleteIfExists(KEY_FILE);
        Files.deleteIfExists(POLICY_FILE);
        Files.deleteIfExists(APPROVAL_KEY_FILE);
    }

    @Autowired MockMvc http;
    @MockitoBean ScopedTransactionReportRepository repository;
    @MockitoBean ScopedDetailReportRepository details;

    @Test void missingInvalidAndExpiredTokensAreRejected() throws Exception {
        String url = "/api/v1/read-only/reports/transactions-by-day";
        http.perform(get(url)).andExpect(status().isUnauthorized());
        http.perform(get(url).header("Authorization", "Bearer " + token("fixture-auditor", "wrong-audience", false)))
                .andExpect(status().isUnauthorized());
        http.perform(get(url).header("Authorization", "Bearer " + token("fixture-auditor", "fixture-audience", true)))
                .andExpect(status().isUnauthorized());
        http.perform(get(url).header("Authorization", "Bearer " + token("fixture-auditor", "fixture-audience", false, "JWT")))
                .andExpect(status().isUnauthorized());
        http.perform(get(url).header("Authorization", "Bearer " + tokenFromIssuer("https://other.example.invalid",
                "fixture-auditor", "fixture-audience", false, "at+jwt", List.of("KIEM_TOAN_VIEN"))))
                .andExpect(status().isUnauthorized());
        verify(repository, never()).query(any(), any(), any());
    }

    @Test void subjectReportAndBranchAreCheckedBeforeRepository() throws Exception {
        String url = "/api/v1/read-only/reports/transactions-by-day";
        http.perform(get(url).header("Authorization", "Bearer " + token("unknown", "fixture-audience", false)))
                .andExpect(status().isForbidden());
        String bearer = "Bearer " + token("fixture-auditor", "fixture-audience", false);
        http.perform(get(url).param("branchId", "99").header("Authorization", bearer)).andExpect(status().isForbidden());
        http.perform(get("/api/v1/read-only/reports/transactions-by-branch").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        http.perform(post(url).header("Authorization", bearer)).andExpect(status().isForbidden());
        verify(repository, never()).query(any(), any(), any());
    }

    @Test void authorizedRequestUsesOnlyTheServerGrantedBranch() throws Exception {
        var scope = new ReadOnlyReportPolicy.Scope(Set.of(7L));
        when(repository.query(eq("transactions-by-day"), eq(scope), any()))
                .thenReturn(new ReportPageDto("transactions-by-day", 1, 10, 0, List.of()));
        String bearer = "Bearer " + token("fixture-auditor", "fixture-audience", false);
        http.perform(get("/api/v1/read-only/session").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("KIEM_TOAN_VIEN"));
        http.perform(get("/api/v1/read-only/reports/transactions-by-day").param("branchId", "7")
                        .header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalCount").value(0))
                .andExpect(jsonPath("$.source").value("ORACLE_REAL"))
                .andExpect(jsonPath("$.status").value("QUERY_SUCCEEDED"))
                .andExpect(jsonPath("$.queriedAt").isString())
                .andExpect(jsonPath("$.durationMs").isNumber());
        verify(repository).query(eq("transactions-by-day"), eq(scope), any());
    }

    @Test void rolesAreVerifiedAndAdministratorsDoNotInheritReportAccess() throws Exception {
        for (String role : List.of("QUAN_TRI_HE_THONG", "QUAN_TRI_VIEN", "GIAO_DICH_VIEN")) {
            String bearer = "Bearer " + tokenWithRoles("fixture-auditor", "fixture-audience", false, "at+jwt", List.of(role));
            http.perform(get("/api/v1/read-only/identity").header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.roles[0]").value(role));
            http.perform(get("/api/v1/read-only/session").header("Authorization", bearer)).andExpect(status().isForbidden());
            http.perform(get("/api/v1/read-only/reports/transactions-by-day").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }
        String unknown = "Bearer " + tokenWithRoles("fixture-auditor", "fixture-audience", false, "at+jwt", List.of("UNRECOGNIZED"));
        http.perform(get("/api/v1/read-only/identity").header("Authorization", unknown)).andExpect(status().isForbidden());
        verify(repository, never()).query(any(), any(), any());
    }

    @Test void newReportUsesAuthorizedDetailAdapterAndRejectsCrossBranch() throws Exception {
        var scope = new ReadOnlyReportPolicy.Scope(Set.of(7L));
        when(details.query(eq("customers"), eq(scope), any())).thenReturn(
                new ReportPageDto("customers", 1, 10, 1, List.of(java.util.Map.of("id", "1", "cnId", "7", "khId", "1"))));
        String bearer = "Bearer " + token("fixture-auditor", "fixture-audience", false);
        String url = "/api/v1/read-only/reports/customers";
        http.perform(get(url).param("branchId", "99").header("Authorization", bearer)).andExpect(status().isForbidden());
        verify(details, never()).query(any(), any(), any());
        http.perform(get(url).param("branchId", "7").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows[0].cnId").value("7"));
        verify(details).query(eq("customers"), eq(scope), any());
    }

    @Test void allNewReportRoutesRequireAuthorizedScopeAndDispatchToTheAdapter() throws Exception {
        var scope = new ReadOnlyReportPolicy.Scope(Set.of(7L));
        String bearer = "Bearer " + token("fixture-auditor", "fixture-audience", false);
        for (String report : ReadOnlyReportCatalog.DECISIONS.keySet()) {
            when(details.query(eq(report), eq(scope), any())).thenReturn(new ReportPageDto(report, 1, 10, 0, List.of()));
            var request = get("/api/v1/read-only/reports/" + report).param("branchId", "7").header("Authorization", bearer);
            if (report.equals("account-statement")) request.param("accountId", "42");
            http.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.reportId").value(report));
            verify(details).query(eq(report), eq(scope), any());
            http.perform(get("/api/v1/read-only/reports/" + report).param("branchId", "99")
                    .header("Authorization", bearer)).andExpect(status().isForbidden());
        }
    }

    private static String token(String subject, String audience, boolean expired) throws Exception {
        return token(subject, audience, expired, "at+jwt");
    }

    private static String token(String subject, String audience, boolean expired, String type) throws Exception {
        return tokenWithRoles(subject, audience, expired, type, List.of("KIEM_TOAN_VIEN"));
    }

    private static String tokenWithRoles(String subject, String audience, boolean expired, String type, List<String> roles) throws Exception {
        return tokenFromIssuer("https://identity.example.invalid", subject, audience, expired, type, roles);
    }

    private static String tokenFromIssuer(String issuer, String subject, String audience, boolean expired, String type, List<String> roles) throws Exception {
        Instant now = Instant.now();
        var claims = new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject(subject)
                .claim("bank_roles", roles)
                .issueTime(Date.from(now.minusSeconds(120))).expirationTime(Date.from(expired ? now.minusSeconds(90) : now.plusSeconds(300))).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(new JOSEObjectType(type)).build(), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) KEYS.getPrivate()));
        return jwt.serialize();
    }
}
