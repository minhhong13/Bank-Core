package vn.bankcore.auth.service;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;
import vn.bankcore.auth.model.AuthUser;

@Service
public class JwtTokenService {
    private final String secretBase64;
    private final String issuer;
    private final String audience;
    private final long ttlSeconds;

    public JwtTokenService(
            @Value("${JWT_HMAC_SECRET_B64:}") String secretBase64,
            @Value("${JWT_ISSUER:bankcore-backend}") String issuer,
            @Value("${JWT_AUDIENCE:bankcore-web}") String audience,
            @Value("${JWT_TTL_SECONDS:900}") long ttlSeconds) {
        this.secretBase64 = secretBase64;
        this.issuer = issuer;
        this.audience = audience;
        this.ttlSeconds = ttlSeconds;
    }

    public boolean isConfigured() {
        return secretBase64 != null && !secretBase64.isBlank()
                && issuer != null && !issuer.isBlank() && audience != null && !audience.isBlank()
                && ttlSeconds >= 60 && ttlSeconds <= 3600;
    }

    public IssuedToken issue(AuthUser user) {
        if (!isConfigured()) throw new IllegalStateException("JWT issuer settings are incomplete.");
        SecretKey key = decodeKey();
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(key));
        Instant now = Instant.now();
        Instant expires = now.plusSeconds(ttlSeconds);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user.username())
                .audience(List.of(audience))
                .issuedAt(now)
                .expiresAt(expires)
                .claim("nd_id", user.ndId())
                .claim("session_version", user.sessionVersion())
                .claim("roles", List.of(user.role()))
                .build();
        String value = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(), claims)).getTokenValue();
        return new IssuedToken(value, expires, ttlSeconds);
    }

    private SecretKey decodeKey() {
        final byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secretBase64);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("JWT_HMAC_SECRET_B64 is malformed.");
        }
        if (bytes.length < 32) throw new IllegalStateException("JWT signing key must contain at least 256 bits.");
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    public record IssuedToken(String value, Instant expiresAt, long expiresIn) {}
}
