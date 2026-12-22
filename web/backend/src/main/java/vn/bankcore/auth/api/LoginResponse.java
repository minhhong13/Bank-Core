package vn.bankcore.auth.api;

public record LoginResponse(
        String userId,
        String username,
        String displayName,
        String role,
        String branchId,
        String branchName,
        long sessionVersion,
        String accessToken,
        String tokenType,
        long expiresIn) {}
