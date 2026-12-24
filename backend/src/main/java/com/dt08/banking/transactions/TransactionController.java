package com.dt08.banking.transactions;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @GetMapping
    public ResponseEntity<List<TransactionService.TransactionResponse>>
            getMyTransactions(@AuthenticationPrincipal Jwt jwt) {

        if (jwt == null) {
            return ResponseEntity.status(401).build();
        }

        String customerIdClaim = jwt.getClaimAsString("customerId");

        if (customerIdClaim == null || customerIdClaim.isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        Long customerId = Long.valueOf(customerIdClaim);

        return ResponseEntity.ok(
                transactionService.getTransactionsByCustomerId(customerId)
        );
    }
}
