package com.bookfarmvilla.dto.response;

import java.time.Instant;

/**
 * Returned ONCE to Admin when issuing a temporary password.
 * The plaintext temporary password is never persisted or logged.
 */
public record IssueTemporaryPasswordResponse(
        String requestId,
        String userId,
        String name,
        String email,
        String mobile,
        String temporaryPassword,
        Instant expiresAt,
        boolean mustChangePassword,
        String issuedByUserId,
        String issuedByName
) {
}
