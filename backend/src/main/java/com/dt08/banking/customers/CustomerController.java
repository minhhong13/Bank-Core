package com.dt08.banking.customers;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping("/me")
    public ResponseEntity<?> getMyProfile(
            @AuthenticationPrincipal Jwt jwt) {

        String customerIdClaim = jwt.getClaimAsString("customerId");

        if (customerIdClaim == null || customerIdClaim.isBlank()) {
            return ResponseEntity.badRequest().body(
                    Map.of("message", "Không tìm thấy mã khách hàng trong token")
            );
        }

        Long customerId = Long.valueOf(customerIdClaim);

        CustomerService.CustomerProfileResponse profile =
                customerService.getProfile(customerId);

        if (profile == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    Map.of("message", "Không tìm thấy hồ sơ khách hàng")
            );
        }

        return ResponseEntity.ok(profile);
    }
}