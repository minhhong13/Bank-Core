package vn.bankcore.readonly;

import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import vn.bankcore.readapi.service.ReadApiException;

/** Identity and roles from the verified resource-server token. Usernames and request parameters never grant scope. */
public record ReadOnlyActor(String issuer, String subject, Set<String> roles) {
    public ReadOnlyActor {
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()
                || !subject.equals(subject.trim()) || subject.length() > 256 || roles == null
                || roles.stream().anyMatch(role -> role == null || role.isBlank())) {
            throw new ReadApiException(401, "AUTH_FAILED", "Phiên đăng nhập không hợp lệ.");
        }
        roles = Set.copyOf(roles);
    }

    static ReadOnlyActor from(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken token) || !token.isAuthenticated()
                || token.getToken().getIssuer() == null) {
            throw new ReadApiException(401, "AUTH_FAILED", "Phiên đăng nhập không hợp lệ.");
        }
        Set<String> roles = token.getAuthorities().stream().map(a -> a.getAuthority())
                .filter(a -> a != null && a.startsWith("ROLE_")).map(a -> a.substring(5))
                .collect(Collectors.toUnmodifiableSet());
        return new ReadOnlyActor(token.getToken().getIssuer().toString(), token.getToken().getSubject(), roles);
    }
}
