package com.dt08.banking.auth;

import com.dt08.banking.auth.dto.LoginRequest;
import com.dt08.banking.auth.dto.RegisterRequest;
import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthService.RegistrationResult> register(
            @Valid @RequestBody RegisterRequest request) {

        AuthService.RegistrationResult result =
                authService.register(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(result);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthService.LoginResult> login(
            @Valid @RequestBody LoginRequest request) {

        AuthService.LoginResult result =
                authService.login(request);

        return ResponseEntity.ok(result);
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getCurrentUser(
            @AuthenticationPrincipal Jwt jwt) {

        Map<String, Object> user = new HashMap<>();

        user.put("userId", jwt.getSubject());
        user.put("customerId", jwt.getClaim("customerId"));
        user.put("employeeId", jwt.getClaim("employeeId"));
        user.put("username", jwt.getClaimAsString("username"));
        user.put("role", jwt.getClaimAsString("role"));

        return ResponseEntity.ok(user);
    }
}