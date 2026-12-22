package vn.bankcore.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.net.URI;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;

/** Starts the real HTTP stack without importing backend/.env or opening a database connection. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.import=optional:file:./m1-test-no-secrets.properties",
        "ORACLE_HOST=",
        "ORACLE_USERNAME=",
        "JWT_ISSUER=m1-http-test",
        "JWT_AUDIENCE=m1-http-test-client",
        "WEB_ALLOWED_ORIGINS=http://localhost:5173"
})
class BankHttpSecurityIntegrationTest {
    private static final byte[] TEST_KEY = new byte[32];

    static {
        new java.security.SecureRandom().nextBytes(TEST_KEY);
    }

    @LocalServerPort private int port;
    @Autowired private TestRestTemplate http;

    @DynamicPropertySource
    static void jwtSigningKey(DynamicPropertyRegistry registry) {
        registry.add("JWT_HMAC_SECRET_B64", () -> Base64.getEncoder().encodeToString(TEST_KEY));
    }

    @Test
    void unauthenticatedRequestGets401AndExpiredJwtGets401() {
        ResponseEntity<String> missing = http.getForEntity(url("/api/v1/auth/me"), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, missing.getStatusCode());

        ResponseEntity<String> expired = exchange("/api/v1/auth/me", HttpMethod.GET,
                bearer(token("GIAO_DICH_VIEN", Instant.now().minusSeconds(120), Instant.now().minusSeconds(60))));
        assertEquals(HttpStatus.UNAUTHORIZED, expired.getStatusCode());
    }

    @Test
    void nonTellerRolesAreRejectedAtHttpSecurityBeforeDatabaseSessionLookup() {
        for (String role : List.of("KHACH_HANG", "KIEM_TOAN_VIEN", "QUAN_TRI")) {
            ResponseEntity<String> customers = exchange("/api/v1/customers", HttpMethod.GET, bearer(token(role)));
            ResponseEntity<String> accounts = exchange("/api/v1/accounts", HttpMethod.GET, bearer(token(role)));
            ResponseEntity<String> tx = exchange("/api/v1/transactions", HttpMethod.GET, bearer(token(role)));
            assertEquals(HttpStatus.FORBIDDEN, customers.getStatusCode(), role + " customers");
            assertEquals(HttpStatus.FORBIDDEN, accounts.getStatusCode(), role + " accounts");
            assertEquals(HttpStatus.FORBIDDEN, tx.getStatusCode(), role + " transactions");
        }
        assertEquals(HttpStatus.FORBIDDEN, exchange("/api/v1/audit-logs", HttpMethod.GET, bearer(token("GIAO_DICH_VIEN"))).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, exchange("/api/v1/reports/reconciliation", HttpMethod.GET, bearer(token("QUAN_TRI"))).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, exchange("/api/v1/users", HttpMethod.GET, bearer(token("KIEM_TOAN_VIEN"))).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, exchange("/api/v1/admin/eod/runs", HttpMethod.GET, bearer(token("GIAO_DICH_VIEN"))).getStatusCode());
    }

    @Test
    void tellerRequestFailsClosedWhenNoDatasourceIsConfigured() {
        ResponseEntity<String> response = exchange("/api/v1/customers", HttpMethod.GET,
                bearer(token("GIAO_DICH_VIEN")));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
    }

    @Test
    void loginReturns503WithoutDatabaseAndLivenessStaysUp() {
        ResponseEntity<String> login = http.postForEntity(url("/api/v1/auth/login"),
                java.util.Map.of("username", "http-test-user", "password", "test-only-placeholder"), String.class);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, login.getStatusCode());

        assertEquals(HttpStatus.OK, http.getForEntity(url("/actuator/health/liveness"), String.class).getStatusCode());
    }

    @Test
    void corsAllowsConfiguredOriginAndRejectsUnconfiguredOrigin() {
        HttpHeaders allowedHeaders = new HttpHeaders();
        allowedHeaders.setOrigin("http://localhost:5173");
        allowedHeaders.setAccessControlRequestMethod(HttpMethod.POST);
        allowedHeaders.setAccessControlRequestHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key"));
        ResponseEntity<String> allowed = exchange("/api/v1/transfers", HttpMethod.OPTIONS,
                new HttpEntity<>(allowedHeaders));
        assertEquals(HttpStatus.OK, allowed.getStatusCode());
        assertEquals("http://localhost:5173", allowed.getHeaders().getAccessControlAllowOrigin());

        HttpHeaders deniedHeaders = new HttpHeaders();
        deniedHeaders.setOrigin("https://unapproved.invalid");
        deniedHeaders.setAccessControlRequestMethod(HttpMethod.GET);
        ResponseEntity<String> denied = exchange("/api/v1/customers", HttpMethod.OPTIONS,
                new HttpEntity<>(deniedHeaders));
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());
        assertEquals(null, denied.getHeaders().getAccessControlAllowOrigin());
    }

    @Test
    void healthCorsUsesTheSameExplicitOriginAllowlist() {
        HttpHeaders allowedHeaders = new HttpHeaders();
        allowedHeaders.setOrigin("http://localhost:5173");
        ResponseEntity<String> allowed = exchange("/actuator/health", HttpMethod.GET, new HttpEntity<>(allowedHeaders));
        assertEquals("http://localhost:5173", allowed.getHeaders().getAccessControlAllowOrigin());

        HttpHeaders deniedHeaders = new HttpHeaders();
        deniedHeaders.setOrigin("https://unapproved.invalid");
        ResponseEntity<String> denied = exchange("/actuator/health", HttpMethod.GET, new HttpEntity<>(deniedHeaders));
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());
        assertEquals(null, denied.getHeaders().getAccessControlAllowOrigin());
    }

    private HttpEntity<Void> bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return new HttpEntity<>(headers);
    }

    private ResponseEntity<String> exchange(String path, HttpMethod method, HttpEntity<?> request) {
        return http.exchange(URI.create(url(path)), method, request, String.class);
    }

    private String url(String path) { return "http://127.0.0.1:" + port + path; }

    private static String token(String role) {
        return token(role, Instant.now().minusSeconds(5), Instant.now().plusSeconds(300));
    }

    private static String token(String role, Instant issuedAt, Instant expiresAt) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(
                new SecretKeySpec(TEST_KEY, "HmacSHA256")));
        var claims = JwtClaimsSet.builder().issuer("m1-http-test").subject("http-test-user")
                .audience(List.of("m1-http-test-client")).issuedAt(issuedAt).expiresAt(expiresAt)
                .claim("nd_id", 71).claim("session_version", 1).claim("roles", List.of(role)).build();
        String value = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        assertNotNull(value);
        return value;
    }
}
