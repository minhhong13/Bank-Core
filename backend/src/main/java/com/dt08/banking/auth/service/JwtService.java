package com.dt08.banking.auth.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final JwtEncoder jwtEncoder;

    public JwtService(JwtEncoder jwtEncoder) {
        this.jwtEncoder = jwtEncoder;
    }

    // Giữ phương thức cũ để tương thích với các vị trí đang sử dụng.
    public String generateToken(
            Long userId,
            Long customerId,
            String username,
            String role) {

        return generateToken(
                userId,
                customerId,
                null,
                username,
                role);
    }

    // Phương thức mới hỗ trợ cả khách hàng và nhân viên.
    public String generateToken(
            Long userId,
            Long customerId,
            Long employeeId,
            String username,
            String role) {

        Instant now = Instant.now();

        JwtClaimsSet.Builder claimsBuilder = JwtClaimsSet.builder()
                .issuer("dt08-banking")
                .issuedAt(now)
                .expiresAt(now.plus(30, ChronoUnit.MINUTES))
                .subject(String.valueOf(userId))
                .claim("username", username)
                .claim("role", role);

        if (customerId != null) {
            claimsBuilder.claim("customerId", customerId);
        }

        if (employeeId != null) {
            claimsBuilder.claim("employeeId", employeeId);
        }

        JwtClaimsSet claims = claimsBuilder.build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();

        return jwtEncoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();
    }
}
