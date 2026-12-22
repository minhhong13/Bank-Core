package vn.bankcore.readonly;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestTemplate;

/** Verifies access tokens using exactly one operator-configured trust source. */
final class ReadOnlyOidcVerifier {
    private static final Set<String> BANK_ROLES = Set.of(
            "GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI_HE_THONG", "QUAN_TRI_VIEN");
    private ReadOnlyOidcVerifier() {}

    static Set<String> roles(Jwt jwt, String claim) {
        if (!present(claim)) return Set.of();
        Object value = jwt.getClaims().get(claim);
        if (value instanceof String role) return BANK_ROLES.contains(role) ? Set.of(role) : Set.of();
        if (value instanceof Collection<?> roles) return roles.stream()
                .filter(String.class::isInstance).map(String.class::cast).filter(BANK_ROLES::contains)
                .collect(Collectors.toUnmodifiableSet());
        return Set.of();
    }

    static NimbusJwtDecoder decoder(String issuer, String keyFile, String jwksUri, String discoveryUri) {
        trustedUri(issuer);
        int sources = (present(keyFile) ? 1 : 0) + (present(jwksUri) ? 1 : 0) + (present(discoveryUri) ? 1 : 0);
        if (sources != 1) throw new IllegalStateException("Configure exactly one read-only identity key source.");
        if (present(keyFile)) {
            return NimbusJwtDecoder.withPublicKey(ReadOnlyReportConfiguration.loadPublicKey(keyFile))
                    .signatureAlgorithm(SignatureAlgorithm.RS256).validateType(false).build();
        }

        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(5));
        var rest = new RestTemplate(factory);
        if (present(discoveryUri)) {
            try {
                Map<?, ?> metadata = rest.getForObject(trustedUri(discoveryUri), Map.class);
                if (metadata == null || !issuer.equals(metadata.get("issuer")) || !(metadata.get("jwks_uri") instanceof String uri)) {
                    throw new IllegalArgumentException();
                }
                jwksUri = uri;
            } catch (RuntimeException invalid) {
                throw new IllegalStateException("Read-only identity discovery failed or issuer did not match.");
            }
        }
        URI keys = trustedUri(jwksUri);
        return NimbusJwtDecoder.withJwkSetUri(keys.toString()).jwsAlgorithm(SignatureAlgorithm.RS256)
                .validateType(false).restOperations(rest).build();
    }

    static OAuth2TokenValidator<Jwt> subjectAndRole(String claim, String value) {
        if (present(claim) != present(value) || (present(claim) && !claim.matches("[A-Za-z][A-Za-z0-9_.:-]{0,127}"))) {
            throw new IllegalStateException("Read-only identity role configuration is incomplete or invalid.");
        }
        return jwt -> {
            Object subject = jwt.getClaims().get("sub");
            boolean valid = subject instanceof String sub && !sub.isBlank() && sub.length() <= 256;
            if (valid && present(claim)) {
                Object roles = jwt.getClaims().get(claim);
                valid = value.equals(roles) || (roles instanceof Collection<?> items && items.contains(value));
            }
            return valid ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        };
    }

    static URI trustedUri(String value) {
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            boolean loopback = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)
                    || "[::1]".equals(host) || "::1".equals(host);
            if (host == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                    || !("https".equalsIgnoreCase(uri.getScheme()) || (loopback && "http".equalsIgnoreCase(uri.getScheme())))) {
                throw new IllegalArgumentException();
            }
            return uri;
        } catch (RuntimeException invalid) {
            throw new IllegalStateException("Read-only identity URL must use HTTPS, or HTTP on loopback for local testing.");
        }
    }

    private static boolean present(String value) { return value != null && !value.isBlank(); }
}
