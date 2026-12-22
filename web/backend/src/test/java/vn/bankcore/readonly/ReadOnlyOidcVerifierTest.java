package vn.bankcore.readonly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

class ReadOnlyOidcVerifierTest {
    @Test void rejectsIncompleteAndInsecureConfiguration() {
        assertThrows(IllegalStateException.class, () -> ReadOnlyOidcVerifier.decoder("https://id.example.invalid", "", "", ""));
        assertThrows(IllegalStateException.class, () -> ReadOnlyOidcVerifier.decoder("https://id.example.invalid", "key", "https://id.example.invalid/keys", ""));
        assertThrows(IllegalStateException.class, () -> ReadOnlyOidcVerifier.trustedUri("http://id.example.invalid"));
        assertThrows(IllegalStateException.class, () -> ReadOnlyOidcVerifier.trustedUri("https://user@id.example.invalid"));
        assertThrows(IllegalStateException.class, () -> ReadOnlyOidcVerifier.subjectAndRole("roles", ""));
        assertEquals("http", ReadOnlyOidcVerifier.trustedUri("http://127.0.0.1:1234").getScheme());
    }

    @Test void verifiesSubjectAndOptionalRoleClaim() {
        var jwt = Jwt.withTokenValue("test-fixture").header("alg", "RS256").subject("fixture-subject")
                .claim("groups", List.of("fixture-audit")).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        assertTrue(ReadOnlyOidcVerifier.subjectAndRole("groups", "fixture-audit").validate(jwt).hasErrors() == false);
        assertTrue(ReadOnlyOidcVerifier.subjectAndRole("groups", "other").validate(jwt).hasErrors());
        var noSubject = Jwt.withTokenValue("test-fixture").header("alg", "RS256").claim("groups", List.of("fixture-audit"))
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        assertTrue(ReadOnlyOidcVerifier.subjectAndRole("", "").validate(noSubject).hasErrors());
    }

    @Test void discoveryChecksIssuerAndJwksSupportsKeyRotation() throws Exception {
        RSAKey first = new RSAKeyGenerator(2048).keyID("first").generate();
        RSAKey second = new RSAKeyGenerator(2048).keyID("second").generate();
        var keys = new AtomicReference<>(first);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String issuer = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/keys", exchange -> {
            byte[] body = new JWKSet(keys.get().toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.createContext("/discovery", exchange -> {
            byte[] body = ("{\"issuer\":\"" + issuer + "\",\"jwks_uri\":\"" + issuer + "/keys\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
        try {
            assertThrows(IllegalStateException.class, () -> ReadOnlyOidcVerifier.decoder(
                    issuer + "/other", "", "", issuer + "/discovery"));
            var decoder = ReadOnlyOidcVerifier.decoder(issuer, "", "", issuer + "/discovery");
            assertEquals("fixture-subject", decoder.decode(token(first, issuer)).getSubject());
            keys.set(second);
            assertEquals("fixture-subject", decoder.decode(token(second, issuer)).getSubject());
            assertThrows(JwtException.class, () -> decoder.decode(token(first, issuer)));
        } finally { server.stop(0); }
    }

    private static String token(RSAKey key, String issuer) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(issuer).subject("fixture-subject").audience("fixture-api")
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(60))).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID())
                .type(new JOSEObjectType("at+jwt")).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }
}
