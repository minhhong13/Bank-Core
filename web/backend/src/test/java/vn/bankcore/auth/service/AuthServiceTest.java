package vn.bankcore.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import vn.bankcore.auth.api.LoginRequest;
import vn.bankcore.auth.model.AuthUser;
import vn.bankcore.auth.repository.AuthRepository;
import vn.bankcore.oracle.OracleSessionExecutor;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock private AuthRepository repository;
    @Mock private JwtTokenService tokens;
    @Mock private ObjectProvider<OracleSessionExecutor> sessionExecutors;
    private BCryptPasswordEncoder encoder;
    private AuthService service;

    @BeforeEach void setUp() {
        encoder = new BCryptPasswordEncoder(10);
        service = new AuthService(repository, tokens, 10, sessionExecutors);
    }

    @Test
    void validStaffCredentialsRecordSuccessAndIssueJwtSession() {
        AuthUser user = new AuthUser(71, "teller", encoder.encode("SecurePass2026"), "GIAO_DICH_VIEN",
                "HOAT_DONG", null, 3, "Giao dịch viên Demo", 4L, "Chi nhánh Demo");
        when(tokens.isConfigured()).thenReturn(true);
        when(repository.findByUsername("teller")).thenReturn(Optional.of(user));
        when(repository.recordLogin("teller", "THANH_CONG", "127.0.0.1", "WEB")).thenReturn(false);
        when(tokens.issue(user)).thenReturn(new JwtTokenService.IssuedToken("signed-test-token", Instant.now().plusSeconds(900), 900));

        var response = service.signIn(new LoginRequest("teller", "SecurePass2026"), "127.0.0.1");

        assertEquals("71", response.userId());
        assertEquals("GIAO_DICH_VIEN", response.role());
        assertEquals("signed-test-token", response.accessToken());
        verify(repository).recordLogin("teller", "THANH_CONG", "127.0.0.1", "WEB");
    }

    @Test
    void badPasswordRecordsFailureAndDoesNotIssueToken() {
        AuthUser user = new AuthUser(71, "teller", encoder.encode("SecurePass2026"), "GIAO_DICH_VIEN",
                "HOAT_DONG", null, 3, "Giao dịch viên Demo", 4L, "Chi nhánh Demo");
        when(tokens.isConfigured()).thenReturn(true);
        when(repository.findByUsername("teller")).thenReturn(Optional.of(user));
        when(repository.recordLogin("teller", "SAI_MAT_KHAU", "127.0.0.1", "WEB")).thenReturn(false);

        assertThrows(AuthFailedException.class,
                () -> service.signIn(new LoginRequest("teller", "wrong-password"), "127.0.0.1"));
        verify(repository).recordLogin("teller", "SAI_MAT_KHAU", "127.0.0.1", "WEB");
    }

    @Test
    void caseVariantRecordsFailureAgainstTheStoredUsername() {
        AuthUser user = new AuthUser(71, "teller", encoder.encode("SecurePass2026"), "GIAO_DICH_VIEN",
                "HOAT_DONG", null, 3, "Giao dịch viên Demo", 4L, "Chi nhánh Demo");
        when(tokens.isConfigured()).thenReturn(true);
        when(repository.findByUsername("TeLlEr")).thenReturn(Optional.of(user));

        assertThrows(AuthFailedException.class,
                () -> service.signIn(new LoginRequest("TeLlEr", "wrong-password"), "127.0.0.1"));
        verify(repository).recordLogin("teller", "SAI_MAT_KHAU", "127.0.0.1", "WEB");
    }

    @Test
    void caseVariantRecordsSuccessAndReloadsTheStoredUsername() {
        AuthUser user = new AuthUser(71, "teller", encoder.encode("SecurePass2026"), "GIAO_DICH_VIEN",
                "HOAT_DONG", null, 3, "Giao dịch viên Demo", 4L, "Chi nhánh Demo");
        when(tokens.isConfigured()).thenReturn(true);
        when(repository.findByUsername("TeLlEr")).thenReturn(Optional.of(user));
        when(repository.findByUsername("teller")).thenReturn(Optional.of(user));
        when(tokens.issue(user)).thenReturn(new JwtTokenService.IssuedToken("signed-test-token", Instant.now().plusSeconds(900), 900));

        var response = service.signIn(new LoginRequest("TeLlEr", "SecurePass2026"), "127.0.0.1");
        assertEquals("teller", response.username());
        verify(repository).recordLogin("teller", "THANH_CONG", "127.0.0.1", "WEB");
    }

    @Test
    void fifthFailureIsReportedAsLockedWhenOraclePackageReportsLock() {
        AuthUser user = new AuthUser(71, "teller", encoder.encode("SecurePass2026"), "GIAO_DICH_VIEN",
                "HOAT_DONG", null, 3, "Giao dịch viên Demo", 4L, "Chi nhánh Demo");
        when(tokens.isConfigured()).thenReturn(true);
        when(repository.findByUsername("teller")).thenReturn(Optional.of(user));
        when(repository.recordLogin("teller", "SAI_MAT_KHAU", "127.0.0.1", "WEB")).thenReturn(true);

        assertThrows(AccountLockedException.class,
                () -> service.signIn(new LoginRequest("teller", "wrong-password"), "127.0.0.1"));
    }

    @Test
    void lockedUserIsNotVerifiedOrIssuedToken() {
        AuthUser user = new AuthUser(71, "teller", encoder.encode("SecurePass2026"), "GIAO_DICH_VIEN",
                "HOAT_DONG", LocalDateTime.now().plusMinutes(10), 3, "Giao dịch viên Demo", 4L, "Chi nhánh Demo");
        when(tokens.isConfigured()).thenReturn(true);
        when(repository.findByUsername("teller")).thenReturn(Optional.of(user));
        when(repository.recordLogin("teller", "BI_KHOA", "127.0.0.1", "WEB")).thenReturn(true);

        assertThrows(AccountLockedException.class,
                () -> service.signIn(new LoginRequest("teller", "SecurePass2026"), "127.0.0.1"));
    }
}
