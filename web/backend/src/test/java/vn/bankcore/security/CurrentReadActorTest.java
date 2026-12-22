package vn.bankcore.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.sql.Connection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.springframework.beans.factory.ObjectProvider;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import vn.bankcore.auth.model.TokenState;
import vn.bankcore.auth.repository.AuthRepository;
import vn.bankcore.auth.repository.AuthUnavailableException;
import vn.bankcore.oracle.OracleSessionExecutor;

@ExtendWith(MockitoExtension.class)
class CurrentReadActorTest {
    @Mock private AuthRepository repository;
    @Mock private ObjectProvider<OracleSessionExecutor> sessionExecutors;
    @Mock private OracleSessionExecutor executor;
    @Mock private Connection connection;

    @org.junit.jupiter.api.BeforeEach void runWorkOnSessionConnection() throws Exception {
        lenient().when(sessionExecutors.getIfAvailable()).thenReturn(executor);
        lenient().doAnswer(invocation -> {
            OracleSessionExecutor.SqlWork<Object> work = invocation.getArgument(1);
            return work.execute(connection);
        }).when(executor).withUserSession(eq(71L), any());
    }

    @AfterEach void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void acceptsOnlyCurrentActiveRoleAndSessionVersion() throws Exception {
        setAuthentication("GIAO_DICH_VIEN", 4);
        when(repository.findTokenState(connection, 71)).thenReturn(Optional.of(new TokenState(4, "HOAT_DONG", "GIAO_DICH_VIEN")));

        ReadActor actor = new CurrentReadActor(repository, sessionExecutors).requireActor();

        assertEquals(new ReadActor(71, "GIAO_DICH_VIEN", 4), actor);
        org.mockito.Mockito.verify(executor).withUserSession(eq(71L), any());
    }

    @Test
    void rejectsRevokedVersionAndInactiveUser() throws Exception {
        setAuthentication("GIAO_DICH_VIEN", 4);
        when(repository.findTokenState(connection, 71)).thenReturn(Optional.of(new TokenState(5, "HOAT_DONG", "GIAO_DICH_VIEN")));
        assertThrows(ApiAuthenticationException.class, () -> new CurrentReadActor(repository, sessionExecutors).requireActor());

        when(repository.findTokenState(connection, 71)).thenReturn(Optional.of(new TokenState(4, "KHOA", "GIAO_DICH_VIEN")));
        assertThrows(ApiAuthenticationException.class, () -> new CurrentReadActor(repository, sessionExecutors).requireActor());
    }

    @Test
    void failsClosedWhenSessionExecutorIsUnavailable() {
        setAuthentication("GIAO_DICH_VIEN", 4);
        when(sessionExecutors.getIfAvailable()).thenReturn(null);
        assertThrows(AuthUnavailableException.class, () -> new CurrentReadActor(repository, sessionExecutors).requireActor());
    }

    @Test
    void rejectsAdditionalUnknownRoleBeforeOpeningAnOracleSession() throws Exception {
        setAuthentication("GIAO_DICH_VIEN", 4);
        var token = ((JwtAuthenticationToken) SecurityContextHolder.getContext().getAuthentication()).getToken();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token, List.of(
                new SimpleGrantedAuthority("ROLE_GIAO_DICH_VIEN"), new SimpleGrantedAuthority("ROLE_UNKNOWN"))));
        assertThrows(ApiAuthenticationException.class, () -> new CurrentReadActor(repository, sessionExecutors).requireActor());
        org.mockito.Mockito.verify(executor, org.mockito.Mockito.never()).withUserSession(
                org.mockito.ArgumentMatchers.anyLong(), any());
    }

    private static void setAuthentication(String role, long version) {
        Jwt token = Jwt.withTokenValue("unit-test-token").header("alg", "HS256").subject("test-user")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300))
                .claim("nd_id", 71).claim("session_version", version).claim("roles", List.of(role)).build();
        var auth = new JwtAuthenticationToken(token, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
