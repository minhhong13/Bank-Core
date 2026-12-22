package vn.bankcore.security;

import static org.junit.jupiter.api.Assertions.assertThrows;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.function.Consumer;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import vn.bankcore.auth.model.AuthUser;
import vn.bankcore.auth.service.JwtTokenService;

class BankJwtValidationTest {
    private static final String ISSUER = "test-bankcore";
    private static final String AUDIENCE = "test-web";

    @Test
    void rejectsBadSignatureIssuerAudienceAndExpiry() {
        byte[] goodBytes = new byte[32];
        Arrays.fill(goodBytes, (byte) 11);
        String goodSecret = Base64.getEncoder().encodeToString(goodBytes);
        NimbusJwtDecoder decoder = BankSecurityConfiguration.jwtDecoder(goodSecret, ISSUER, AUDIENCE);
        AuthUser user = new AuthUser(71, "test-user", "unused", "GIAO_DICH_VIEN", "HOAT_DONG", null,
                3, "Tester", 4L, "Test branch");

        byte[] otherBytes = new byte[32];
        Arrays.fill(otherBytes, (byte) 12);
        String wrongSignature = new JwtTokenService(Base64.getEncoder().encodeToString(otherBytes), ISSUER, AUDIENCE, 900)
                .issue(user).value();
        String wrongIssuer = new JwtTokenService(goodSecret, "wrong-issuer", AUDIENCE, 900).issue(user).value();
        String wrongAudience = new JwtTokenService(goodSecret, ISSUER, "wrong-audience", 900).issue(user).value();
        String expired = issue(goodBytes, ISSUER, AUDIENCE, Instant.now().minusSeconds(3600), Instant.now().minusSeconds(1800));

        assertThrows(JwtException.class, () -> decoder.decode(wrongSignature));
        assertThrows(JwtException.class, () -> decoder.decode(wrongIssuer));
        assertThrows(JwtException.class, () -> decoder.decode(wrongAudience));
        assertThrows(JwtException.class, () -> decoder.decode(expired));
    }

    @Test
    void rejectsSigningKeyBelowMinimumLength() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[31]);
        assertThrows(IllegalStateException.class,
                () -> BankSecurityConfiguration.jwtDecoder(shortKey, ISSUER, AUDIENCE));
    }

    @Test
    void requiresExpirationSubjectAndExactlyOneKnownRoleWithValidIdentityClaims() {
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) 23);
        var decoder = BankSecurityConfiguration.jwtDecoder(Base64.getEncoder().encodeToString(key), ISSUER, AUDIENCE);
        Map<String, Object> valid = new HashMap<>();
        valid.put("sub", "test-user");
        valid.put("exp", Instant.now().plusSeconds(300));
        valid.put("nd_id", 71);
        valid.put("session_version", 3);
        valid.put("roles", List.of("GIAO_DICH_VIEN"));
        decoder.decode(issueClaims(key, valid));

        for (String missing : List.of("sub", "exp", "nd_id", "session_version", "roles")) {
            var claims = new HashMap<>(valid);
            claims.remove(missing);
            assertThrows(JwtException.class, () -> decoder.decode(issueClaims(key, claims)), missing);
        }
        for (Consumer<Map<String, Object>> invalid : List.<Consumer<Map<String, Object>>>of(
                c -> c.put("sub", " "), c -> c.put("nd_id", -1), c -> c.put("nd_id", 1.5),
                c -> c.put("session_version", -1), c -> c.put("roles", List.of("UNKNOWN")),
                c -> c.put("roles", List.of("GIAO_DICH_VIEN", "QUAN_TRI")),
                c -> c.put("roles", List.of("GIAO_DICH_VIEN", "UNKNOWN")))) {
            var claims = new HashMap<>(valid);
            invalid.accept(claims);
            assertThrows(JwtException.class, () -> decoder.decode(issueClaims(key, claims)));
        }
    }

    private static String issueClaims(byte[] keyBytes, Map<String, Object> values) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(new SecretKeySpec(keyBytes, "HmacSHA256")));
        var claims = JwtClaimsSet.builder().issuer(ISSUER).audience(List.of(AUDIENCE)).issuedAt(Instant.now())
                .claims(map -> map.putAll(values)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private static String issue(byte[] keyBytes, String issuer, String audience, Instant issuedAt, Instant expiresAt) {
        var key = new SecretKeySpec(keyBytes, "HmacSHA256");
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(key));
        var claims = JwtClaimsSet.builder().issuer(issuer).subject("test-user").audience(List.of(audience))
                .issuedAt(issuedAt).expiresAt(expiresAt).claim("nd_id", 71).claim("session_version", 3)
                .claim("roles", List.of("GIAO_DICH_VIEN")).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
