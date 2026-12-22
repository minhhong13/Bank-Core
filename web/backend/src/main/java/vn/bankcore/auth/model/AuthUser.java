package vn.bankcore.auth.model;

import java.time.LocalDateTime;

/** Internal credential row. Never serialize or log this value. */
public record AuthUser(
        long ndId,
        String username,
        String passwordHash,
        String role,
        String status,
        LocalDateTime lockedUntil,
        long sessionVersion,
        String displayName,
        Long branchId,
        String branchName) {}
