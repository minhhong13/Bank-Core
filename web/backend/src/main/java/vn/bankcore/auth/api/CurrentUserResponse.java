package vn.bankcore.auth.api;

/** Safe identity fields for the authenticated user's own session. */
public record CurrentUserResponse(
        String userId,
        String username,
        String displayName,
        String role,
        String branchId,
        String branchName,
        long sessionVersion) {}
