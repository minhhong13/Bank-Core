package com.dt08.banking.accounts;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public ResponseEntity<List<AccountService.AccountResponse>> getMyAccounts(
            @AuthenticationPrincipal Jwt jwt) {

        String customerIdClaim = jwt.getClaimAsString("customerId");

        if (customerIdClaim == null || customerIdClaim.isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        Long customerId = Long.valueOf(customerIdClaim);

        return ResponseEntity.ok(
                accountService.getAccountsByCustomerId(customerId)
        );
    }
}