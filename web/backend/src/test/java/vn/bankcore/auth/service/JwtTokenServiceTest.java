package vn.bankcore.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Base64;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import vn.bankcore.auth.model.AuthUser;

class JwtTokenServiceTest {
    @Test
    void issuedTokenHasIssuerAudienceRoleAndVersionClaims() {
        byte[] keyBytes = new byte[32];
        java.util.Arrays.fill(keyBytes, (byte) 7);
        String secret = Base64.getEncoder().encodeToString(keyBytes);
        JwtTokenService service = new JwtTokenService(secret, "test-bankcore", "test-web", 900);
        AuthUser user = new AuthUser(71, "teller", "unused", "GIAO_DICH_VIEN", "HOAT_DONG", null,
                8, "Giao dịch viên Demo", 4L, "Chi nhánh Demo");

        JwtTokenService.IssuedToken issued = service.issue(user);
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(keyBytes, "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>("aud", values -> values.contains("test-web"));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer("test-bankcore"), audience));

        Jwt decoded = decoder.decode(issued.value());
        assertEquals("teller", decoded.getSubject());
        assertEquals(71L, ((Number) decoded.getClaims().get("nd_id")).longValue());
        assertEquals(8L, ((Number) decoded.getClaims().get("session_version")).longValue());
        assertEquals(List.of("GIAO_DICH_VIEN"), decoded.getClaimAsStringList("roles"));
    }
}
