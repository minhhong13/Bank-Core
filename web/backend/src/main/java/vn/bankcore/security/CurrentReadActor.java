package vn.bankcore.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.ObjectProvider;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;
import vn.bankcore.auth.model.TokenState;
import vn.bankcore.auth.repository.AuthRepository;
import vn.bankcore.auth.repository.AuthUnavailableException;
import vn.bankcore.oracle.OracleSessionExecutor;

@Component
public class CurrentReadActor {
    private final AuthRepository authRepository;
    private final ObjectProvider<OracleSessionExecutor> sessionExecutors;

    public CurrentReadActor(AuthRepository authRepository, ObjectProvider<OracleSessionExecutor> sessionExecutors) {
        this.authRepository = authRepository;
        this.sessionExecutors = sessionExecutors;
    }

    public ReadActor requireActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            throw new ApiAuthenticationException();
        }
        if (jwtAuthentication.getToken().getSubject() == null || jwtAuthentication.getToken().getSubject().isBlank()) {
            throw new ApiAuthenticationException();
        }
        Object claim = jwtAuthentication.getToken().getClaims().get("nd_id");
        long ndId;
        try {
            ndId = new BigDecimal(String.valueOf(claim)).longValueExact();
        } catch (RuntimeException invalidClaim) {
            throw new ApiAuthenticationException();
        }
        if (ndId <= 0) throw new ApiAuthenticationException();

        Set<String> roles = jwtAuthentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(value -> value.startsWith("ROLE_"))
                .map(value -> value.substring("ROLE_".length()))
                .collect(Collectors.toSet());
        if (roles.size() != 1) throw new ApiAuthenticationException();
        String role = roles.iterator().next();
        if (!Set.of("GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI", "KHACH_HANG").contains(role)) {
            throw new ApiAuthenticationException();
        }
        long version;
        try {
            version = new BigDecimal(String.valueOf(jwtAuthentication.getToken().getClaims().get("session_version"))).longValueExact();
        } catch (RuntimeException invalidClaim) {
            throw new ApiAuthenticationException();
        }
        if (version < 0) throw new ApiAuthenticationException();
        OracleSessionExecutor executor = sessionExecutors.getIfAvailable();
        if (executor == null) throw new AuthUnavailableException();
        final TokenState current;
        try {
            current = executor.withUserSession(ndId, connection ->
                    authRepository.findTokenState(connection, ndId).orElseThrow(ApiAuthenticationException::new));
        } catch (SQLException failure) {
            throw new AuthUnavailableException(failure);
        }
        if (!"HOAT_DONG".equals(current.status()) || current.sessionVersion() != version || !role.equals(current.role())) {
            throw new ApiAuthenticationException();
        }
        return new ReadActor(ndId, role, version);
    }
}
