package com.dt08.banking.transfers;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    public record TransferRequest(
            @NotNull @Positive Long sourceAccountId,
            @NotBlank String destinationAccountNumber,
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @Size(max = 500) String description) {
    }

    @GetMapping("/recipient/{accountNumber}")
    public ResponseEntity<TransferService.RecipientResponse> findRecipient(
            @PathVariable String accountNumber) {

        return ResponseEntity.ok(
                transferService.findRecipient(accountNumber));
    }

    @PostMapping
    public ResponseEntity<TransferService.TransferResponse> transfer(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody TransferRequest request) {

        if (jwt == null) {
            return ResponseEntity.status(401).build();
        }

        String customerIdClaim = jwt.getClaimAsString("customerId");

        if (customerIdClaim == null || customerIdClaim.isBlank()) {
            return ResponseEntity.status(401).build();
        }

        Long customerId;

        try {
            customerId = Long.valueOf(customerIdClaim);
        } catch (NumberFormatException ex) {
            return ResponseEntity.status(401).build();
        }

        return ResponseEntity.ok(
                transferService.transfer(
                        customerId,
                        request.sourceAccountId(),
                        request.destinationAccountNumber(),
                        request.amount(),
                        request.description()));
    }
}
