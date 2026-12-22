package vn.bankcore.security;

import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.time.Instant;
import java.math.BigDecimal;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import vn.bankcore.readapi.api.ApiError;

@Configuration
public class BankSecurityConfiguration {
    @Bean
    CorsConfigurationSource bankCorsConfigurationSource(
            @Value("${WEB_ALLOWED_ORIGINS:http://127.0.0.1:5173,http://localhost:5173}") String allowedOrigins) {
        List<String> origins = java.util.Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(origin -> !origin.isEmpty()).toList();
        CorsConfiguration apiCors = new CorsConfiguration();
        apiCors.setAllowedOrigins(origins);
        apiCors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        apiCors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key"));
        apiCors.setAllowCredentials(false);
        CorsConfiguration authCors = new CorsConfiguration();
        authCors.setAllowedOrigins(origins);
        authCors.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        authCors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        authCors.setAllowCredentials(false);
        CorsConfiguration healthCors = new CorsConfiguration();
        healthCors.setAllowedOrigins(origins);
        healthCors.setAllowedMethods(List.of("GET", "OPTIONS"));
        healthCors.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/actuator/health", healthCors);
        source.registerCorsConfiguration("/api/v1/auth/**", authCors);
        source.registerCorsConfiguration("/api/v1/**", apiCors);
        return source;
    }

    @Bean
    SecurityFilterChain bankSecurityFilterChain(
            HttpSecurity http,
            @Value("${JWT_HMAC_SECRET_B64:}") String secretBase64,
            @Value("${JWT_ISSUER:bankcore-backend}") String issuer,
            @Value("${JWT_AUDIENCE:bankcore-web}") String audience,
            @Qualifier("bankCorsConfigurationSource") CorsConfigurationSource corsConfigurationSource,
            ObjectMapper objectMapper) throws Exception {
        http.cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers("/api/v1/customers/**", "/api/v1/accounts/**",
                                "/api/v1/transfers/**", "/api/v1/transactions/**").hasRole("GIAO_DICH_VIEN")
                        .requestMatchers("/api/v1/audit-logs/**").hasAnyRole("KIEM_TOAN_VIEN", "QUAN_TRI")
                        .requestMatchers("/api/v1/reports/reconciliation").hasRole("KIEM_TOAN_VIEN")
                        .requestMatchers("/api/v1/reports/**").hasAnyRole("KIEM_TOAN_VIEN", "QUAN_TRI")
                        .requestMatchers("/api/v1/dashboard/summary").hasAnyRole("GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI")
                        .requestMatchers(HttpMethod.GET, "/api/v1/branches", "/api/v1/account-types", "/api/v1/interest-rates")
                                .hasAnyRole("GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/account-types/*/limits").hasRole("QUAN_TRI")
                        .requestMatchers(HttpMethod.POST, "/api/v1/interest-rates").hasRole("QUAN_TRI")
                        .requestMatchers("/api/v1/users/**", "/api/v1/admin/**").hasRole("QUAN_TRI")
                        .requestMatchers("/api/v1/**").authenticated()
                        .anyRequest().denyAll());

        if (secretBase64 == null || secretBase64.isBlank() || issuer == null || issuer.isBlank()
                || audience == null || audience.isBlank()) {
            // Fail closed until the operator injects a high-entropy key through the environment/secret store.
            http.exceptionHandling(errors -> errors
                    .authenticationEntryPoint((request, response, failure) -> writeUnavailable(objectMapper, response))
                    .accessDeniedHandler((request, response, failure) -> writeUnavailable(objectMapper, response)));
        } else {
            NimbusJwtDecoder decoder = jwtDecoder(secretBase64, issuer, audience);
            http.oauth2ResourceServer(resource -> resource.jwt(jwt -> jwt
                    .decoder(decoder)
                    .jwtAuthenticationConverter(jwtAuthenticationConverter("roles")))
                    .authenticationEntryPoint((request, response, failure) -> writeApiError(objectMapper, response,
                            HttpStatus.UNAUTHORIZED, "AUTH_FAILED", "Sai tên đăng nhập hoặc mật khẩu."))
                    .accessDeniedHandler((request, response, failure) -> writeApiError(objectMapper, response,
                            HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập.")));
        }
        return http.build();
    }

    static SecretKey decodeKey(String secretBase64) {
        final byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(secretBase64);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("JWT signing key must be valid Base64.");
        }
        if (keyBytes.length < 32) throw new IllegalStateException("JWT signing key must contain at least 256 bits.");
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    static NimbusJwtDecoder jwtDecoder(String secretBase64, String issuer, String audience) {
        SecretKey secretKey = decodeKey(secretBase64);
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey).macAlgorithm(MacAlgorithm.HS256).build();
        OAuth2TokenValidator<Jwt> audienceValidator = new JwtClaimValidator<Collection<String>>(
                "aud", values -> values != null && values.contains(audience));
        OAuth2TokenValidator<Jwt> expirationRequired = new JwtClaimValidator<Instant>("exp", value -> value != null);
        OAuth2TokenValidator<Jwt> claimsRequired = jwt -> {
            Object subject = jwt.getClaims().get("sub");
            Object roles = jwt.getClaims().get("roles");
            boolean valid = subject instanceof String name && !name.isBlank()
                    && positiveInteger(jwt.getClaims().get("nd_id"), false)
                    && positiveInteger(jwt.getClaims().get("session_version"), true)
                    && roles instanceof Collection<?> values && values.size() == 1
                    && values.iterator().next() instanceof String role
                    && Set.of("GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI", "KHACH_HANG").contains(role);
            return valid ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer), audienceValidator, expirationRequired, claimsRequired));
        return decoder;
    }

    private static boolean positiveInteger(Object value, boolean allowZero) {
        if (!(value instanceof Number)) return false;
        try {
            long number = new BigDecimal(value.toString()).longValueExact();
            return allowZero ? number >= 0 : number > 0;
        } catch (ArithmeticException | NumberFormatException invalid) {
            return false;
        }
    }

    private static void writeUnavailable(ObjectMapper mapper, jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        writeApiError(mapper, response, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "Dịch vụ xác thực chưa được cấu hình.");
    }

    private static void writeApiError(ObjectMapper mapper, jakarta.servlet.http.HttpServletResponse response,
            HttpStatus status, String code, String message) throws java.io.IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), new ApiError(code, message));
    }

    private Converter<Jwt, ? extends AbstractAuthenticationToken> jwtAuthenticationConverter(String roleClaim) {
        JwtGrantedAuthoritiesConverter authoritiesConverter = new JwtGrantedAuthoritiesConverter();
        authoritiesConverter.setAuthoritiesClaimName(roleClaim);
        authoritiesConverter.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authoritiesConverter);
        return converter;
    }
}
