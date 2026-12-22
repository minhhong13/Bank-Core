package vn.bankcore.auth.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.sql.CallableStatement;
import java.sql.Types;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import vn.bankcore.auth.api.ChangePasswordRequest;
import vn.bankcore.auth.api.CurrentUserResponse;
import vn.bankcore.auth.api.LoginRequest;
import vn.bankcore.auth.api.LoginResponse;
import vn.bankcore.auth.model.AuthUser;
import vn.bankcore.auth.repository.AuthRepository;
import vn.bankcore.auth.repository.AuthUnavailableException;
import vn.bankcore.oracle.OracleSessionExecutor;
import vn.bankcore.readapi.service.OracleErrorMapper;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.ReadActor;

@Service
public class AuthService {
    private static final Set<String> WEB_ROLES = Set.of("GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI");
    private static final ZoneId BANK_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final AuthRepository repository;
    private final JwtTokenService tokens;
    private final BCryptPasswordEncoder passwordEncoder;
    private final String dummyPasswordHash;
    private final ObjectProvider<OracleSessionExecutor> sessionExecutors;

    public AuthService(AuthRepository repository, JwtTokenService tokens,
            @Value("${bank.auth.bcrypt-strength:10}") int strength,
            ObjectProvider<OracleSessionExecutor> sessionExecutors) {
        if (strength < 10 || strength > 14) throw new IllegalArgumentException("BCrypt strength must be 10..14.");
        this.repository = repository;
        this.tokens = tokens;
        this.passwordEncoder = new BCryptPasswordEncoder(strength);
        this.dummyPasswordHash = passwordEncoder.encode("bank-core-non-user-timing-sentinel");
        this.sessionExecutors = sessionExecutors;
    }

    public LoginResponse signIn(LoginRequest request, String remoteAddress) {
        if (!tokens.isConfigured()) throw new AuthUnavailableException();
        String username = request.username().trim();
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new vn.bankcore.readapi.service.ReadApiException(400, "INVALID_REQUEST", "Dữ liệu gửi lên không hợp lệ.");
        }
        AuthUser user = repository.findByUsername(username).orElse(null);
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyPasswordHash);
            repository.recordLogin(username, "SAI_MAT_KHAU", remoteAddress, "WEB");
            throw new AuthFailedException();
        }
        if (!"HOAT_DONG".equals(user.status())) {
            repository.recordLogin(user.username(), "BI_KHOA", remoteAddress, "WEB");
            throw new AuthFailedException();
        }
        if (isLocked(user.lockedUntil())) {
            repository.recordLogin(user.username(), "BI_KHOA", remoteAddress, "WEB");
            throw new AccountLockedException();
        }

        final boolean matches;
        try {
            matches = passwordEncoder.matches(request.password(), user.passwordHash());
        } catch (IllegalArgumentException invalidStoredHash) {
            throw new AuthUnavailableException(invalidStoredHash);
        }
        if (!matches) {
            if (repository.recordLogin(user.username(), "SAI_MAT_KHAU", remoteAddress, "WEB")) {
                throw new AccountLockedException();
            }
            throw new AuthFailedException();
        }

        if (repository.recordLogin(user.username(), "THANH_CONG", remoteAddress, "WEB")) {
            throw new AccountLockedException();
        }
        AuthUser current = repository.findByUsername(user.username()).orElseThrow(AuthFailedException::new);
        if (!"HOAT_DONG".equals(current.status()) || current.sessionVersion() != user.sessionVersion()) {
            throw new AuthFailedException();
        }
        if (!WEB_ROLES.contains(current.role())) throw new AuthRoleNotAllowedException();
        if (current.branchId() == null || current.displayName() == null || current.branchName() == null) {
            throw new AuthUnavailableException();
        }

        JwtTokenService.IssuedToken token;
        try {
            token = tokens.issue(current);
        } catch (IllegalStateException invalidJwtConfiguration) {
            throw new AuthUnavailableException(invalidJwtConfiguration);
        }
        return new LoginResponse(Long.toString(current.ndId()), current.username(), current.displayName(), current.role(),
                Long.toString(current.branchId()), current.branchName(), current.sessionVersion(), token.value(), "Bearer", token.expiresIn());
    }

    public CurrentUserResponse currentUser(ReadActor actor) {
        OracleSessionExecutor executor = sessionExecutors.getIfAvailable();
        if (executor == null) throw new AuthUnavailableException();
        try {
            return executor.withUserSession(actor.ndId(), connection -> {
                AuthUser user = repository.findById(connection, actor.ndId()).orElseThrow(AuthFailedException::new);
                if (!"HOAT_DONG".equals(user.status()) || !actor.role().equals(user.role())
                        || actor.sessionVersion() != user.sessionVersion()) throw new AuthFailedException();
                return new CurrentUserResponse(Long.toString(user.ndId()), user.username(), user.displayName(), user.role(),
                        user.branchId() == null ? null : Long.toString(user.branchId()), user.branchName(), user.sessionVersion());
            });
        } catch (java.sql.SQLException failure) {
            throw new AuthUnavailableException(failure);
        }
    }

    public LoginResponse changePassword(ReadActor actor, ChangePasswordRequest request) {
        if (request.oldPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new vn.bankcore.readapi.service.ReadApiException(400, "INVALID_REQUEST", "Dữ liệu gửi lên không hợp lệ.");
        }
        byte[] newPasswordBytes = request.newPassword().getBytes(StandardCharsets.UTF_8);
        if (newPasswordBytes.length > 72 || !request.newPassword().matches(".*[A-Za-z].*")) {
            // BCrypt considers only the first 72 bytes; reject inputs that would otherwise collide.
            throw new vn.bankcore.readapi.service.ReadApiException(400, "INVALID_REQUEST", "Dữ liệu gửi lên không hợp lệ.");
        }
        if (!request.newPassword().matches(".*\\d.*") || request.newPassword().equals(request.oldPassword())) {
            throw new vn.bankcore.readapi.service.ReadApiException(400, "INVALID_REQUEST", "Dữ liệu gửi lên không hợp lệ.");
        }
        OracleSessionExecutor executor = sessionExecutors.getIfAvailable();
        if (executor == null) throw new AuthUnavailableException();
        String newHash = passwordEncoder.encode(request.newPassword());
        try {
            return executor.withUserTransaction(actor.ndId(), connection -> {
                AuthUser current = repository.findById(connection, actor.ndId()).orElseThrow(AuthFailedException::new);
                if (!"HOAT_DONG".equals(current.status()) || !actor.role().equals(current.role())
                        || actor.sessionVersion() != current.sessionVersion()) throw new AuthFailedException();
                final boolean oldPasswordValid;
                try {
                    oldPasswordValid = passwordEncoder.matches(request.oldPassword(), current.passwordHash());
                } catch (IllegalArgumentException invalidStoredHash) {
                    throw new AuthUnavailableException(invalidStoredHash);
                }
                if (!oldPasswordValid) throw new AuthFailedException();
                try (CallableStatement call = connection.prepareCall(
                        "{ call DT08_OWNER.PKG_AUTH.doi_mat_khau(?, ?, ?) }")) {
                    call.setLong(1, actor.ndId());
                    call.setString(2, newHash);
                    call.registerOutParameter(3, Types.NUMERIC);
                    call.execute();
                    long newVersion = call.getLong(3);
                    AuthUser updated = new AuthUser(current.ndId(), current.username(), newHash, current.role(), current.status(),
                            current.lockedUntil(), newVersion, current.displayName(), current.branchId(), current.branchName());
                    JwtTokenService.IssuedToken token = tokens.issue(updated);
                    return new LoginResponse(Long.toString(updated.ndId()), updated.username(), updated.displayName(), updated.role(),
                            Long.toString(updated.branchId()), updated.branchName(), newVersion, token.value(), "Bearer", token.expiresIn());
                }
            });
        } catch (java.sql.SQLException failure) {
            ReadApiException mapped = OracleErrorMapper.map(failure);
            if (mapped.status() != 500) {
                throw mapped;
            }
            throw new AuthUnavailableException(failure);
        }
    }

    private static boolean isLocked(LocalDateTime lockedUntil) {
        return lockedUntil != null && lockedUntil.isAfter(LocalDateTime.now(BANK_ZONE));
    }
}
