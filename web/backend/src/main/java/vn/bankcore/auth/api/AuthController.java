package vn.bankcore.auth.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.bankcore.auth.service.AuthService;
import vn.bankcore.security.ReadActor;
import vn.bankcore.security.CurrentReadActor;
import vn.bankcore.oracle.OracleOperationGate;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService authService;
    private final CurrentReadActor currentActor;
    private final OracleOperationGate operationGate;

    public AuthController(AuthService authService, CurrentReadActor currentActor, OracleOperationGate operationGate) {
        this.authService = authService;
        this.currentActor = currentActor;
        this.operationGate = operationGate;
    }

    @PostMapping("/login")
    public LoginResponse signIn(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        return authService.signIn(request, servletRequest.getRemoteAddr());
    }

    @PostMapping("/change-password")
    public LoginResponse changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        return authService.changePassword(currentActor.requireActor(), request);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        currentActor.requireActor();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public CurrentUserResponse currentUser() {
        ReadActor actor = currentActor.requireActor();
        return authService.currentUser(actor);
    }

    @GetMapping("/capabilities")
    public Map<String, Boolean> capabilities() {
        currentActor.requireActor();
        return Map.of("oracleWrites", operationGate.writesEnabled());
    }
}
