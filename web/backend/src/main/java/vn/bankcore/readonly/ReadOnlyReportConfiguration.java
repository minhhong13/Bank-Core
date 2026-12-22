package vn.bankcore.readonly;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.http.MediaType;
import vn.bankcore.readapi.api.ApiError;

/** Identity verification is optional; report access additionally requires a server-approved scope. */
@Configuration
@ConditionalOnProperty(name = "BANK_READ_ONLY_REPORTS_ENABLED", havingValue = "true")
public class ReadOnlyReportConfiguration {
    private static final Logger LOG = LoggerFactory.getLogger(ReadOnlyReportConfiguration.class);

    @Bean
    ReadOnlyScopeResolver readOnlyReportPolicy(@Value("${BANK_READ_ONLY_POLICY_FILE:}") String path,
            @Value("${BANK_READ_ONLY_ISSUER:}") String issuer,
            @Value("${BANK_READ_ONLY_APPROVAL_PUBLIC_KEY_FILE:}") String keyFile,
            @Value("${BANK_READ_ONLY_APPROVAL_KEY_SHA256:}") String keyFingerprint) {
        if (path.isBlank()) {
            LOG.info("Read-only branch policy state=NOT_CONFIGURED; data access remains denied");
            return ReadOnlyReportPolicy.denyAll();
        }
        try {
            Path bundle = Path.of(path);
            if (!bundle.isAbsolute() || issuer.isBlank()) throw new IllegalArgumentException();
            var key = ApprovedBranchMapping.trustKey(Path.of(keyFile), keyFingerprint);
            return new ApprovedBranchScopeResolver(bundle, key, issuer, java.time.Clock.systemUTC());
        } catch (Exception invalid) {
            throw new IllegalStateException("Read-only approval trust configuration is missing or invalid.");
        }
    }

    @Bean("readOnlyReportSecurity")
    @Order(1)
    SecurityFilterChain readOnlySecurity(HttpSecurity http,
            @Qualifier("bankCorsConfigurationSource") CorsConfigurationSource cors,
            ObjectMapper mapper,
            @Value("${BANK_READ_ONLY_ISSUER:}") String issuer,
            @Value("${BANK_READ_ONLY_AUDIENCE:}") String audience,
            @Value("${BANK_READ_ONLY_PUBLIC_KEY_FILE:}") String keyFile,
            @Value("${BANK_READ_ONLY_JWKS_URI:}") String jwksUri,
            @Value("${BANK_READ_ONLY_DISCOVERY_URI:}") String discoveryUri,
            @Value("${BANK_READ_ONLY_ROLE_CLAIM:}") String roleClaim,
            @Value("${BANK_READ_ONLY_ROLES_CLAIM:}") String rolesClaim,
            @Value("${BANK_READ_ONLY_AUDITOR_ROLE_VALUE:}") String roleValue) throws Exception {
        if (issuer.isBlank() || audience.isBlank()) throw new IllegalStateException("Read-only identity configuration is incomplete.");
        if (rolesClaim.isBlank() && roleClaim.isBlank()) {
            throw new IllegalStateException("Read-only role mapping is required.");
        }
        NimbusJwtDecoder decoder = ReadOnlyOidcVerifier.decoder(issuer, keyFile, jwksUri, discoveryUri);
        OAuth2TokenValidator<Jwt> accessTokenType = jwt -> {
            Object type = jwt.getHeaders().get("typ");
            return "at+jwt".equalsIgnoreCase(String.valueOf(type)) || "application/at+jwt".equalsIgnoreCase(String.valueOf(type))
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<Collection<String>>("aud", values -> values != null && values.contains(audience)),
                new JwtClaimValidator<Instant>("exp", Objects::nonNull),
                ReadOnlyOidcVerifier.subjectAndRole(roleClaim, roleValue), accessTokenType));
        if (!rolesClaim.isBlank() && !rolesClaim.matches("[A-Za-z][A-Za-z0-9_.:-]{0,127}")) {
            throw new IllegalStateException("Read-only role claim is invalid.");
        }
        var converter = new JwtAuthenticationConverter();
        // The legacy single-role configuration is validated by subjectAndRole above.
        // Its explicitly configured value denotes the auditor role.
        converter.setJwtGrantedAuthoritiesConverter(jwt -> (rolesClaim.isBlank()
                ? Set.of("KIEM_TOAN_VIEN") : ReadOnlyOidcVerifier.roles(jwt, rolesClaim)).stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role)).collect(Collectors.toSet()));
        http.securityMatcher("/api/v1/read-only/**")
                .cors(c -> c.configurationSource(cors))
                .csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> {
                    if (!rolesClaim.isBlank()) {
                        a.requestMatchers(HttpMethod.GET, "/api/v1/read-only/identity")
                                .hasAnyRole("GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI_HE_THONG", "QUAN_TRI_VIEN");
                        a.requestMatchers(HttpMethod.GET, "/api/v1/read-only/session", "/api/v1/read-only/reports/**")
                                .hasRole("KIEM_TOAN_VIEN");
                    } else {
                        a.requestMatchers(HttpMethod.GET, "/api/v1/read-only/session", "/api/v1/read-only/reports/**")
                                .hasRole("KIEM_TOAN_VIEN");
                    }
                    a.anyRequest().denyAll();
                })
                .oauth2ResourceServer(o -> o.jwt(j -> {
                    j.decoder(decoder);
                    j.jwtAuthenticationConverter(converter);
                })
                        .authenticationEntryPoint((request, response, failure) -> {
                            response.setStatus(401);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            mapper.writeValue(response.getOutputStream(), new ApiError("AUTH_FAILED", "Phiên đăng nhập không hợp lệ hoặc đã hết hạn."));
                        })
                        .accessDeniedHandler((request, response, failure) -> {
                            response.setStatus(403);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            mapper.writeValue(response.getOutputStream(), new ApiError("FORBIDDEN", "Bạn không có quyền truy cập."));
                        }));
        return http.build();
    }

    private static Path absolutePath(String value) {
        Path path = Path.of(value);
        if (value.isBlank() || !path.isAbsolute() || !Files.isRegularFile(path)) {
            throw new IllegalArgumentException("A mounted configuration file is required.");
        }
        return path;
    }

    static RSAPublicKey loadPublicKey(String file) {
        try {
            String pem = Files.readString(absolutePath(file), StandardCharsets.US_ASCII).trim();
            if (!pem.startsWith("-----BEGIN PUBLIC KEY-----") || !pem.endsWith("-----END PUBLIC KEY-----")) {
                throw new IllegalArgumentException();
            }
            String body = pem.replace("-----BEGIN PUBLIC KEY-----", "").replace("-----END PUBLIC KEY-----", "").replaceAll("\\s", "");
            var key = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(body)));
            if (key.getModulus().bitLength() < 2048) throw new IllegalArgumentException();
            return key;
        } catch (Exception invalid) {
            throw new IllegalStateException("Read-only identity public key is missing or invalid.");
        }
    }
}
