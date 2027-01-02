package com.bookfarmvilla.dto.response;

import java.time.Instant;

/**
 * One-time temporary password issued by Super Admin for a Content Creator.
 * Plaintext tempPassword is returned ONCE in this HTTP response and is never
 * stored or logged anywhere.
 */
public record ContentCreatorTempPasswordResponse(
        String creatorId,
        String userId,
        String name,
        String email,
        String mobile,
        String tempPassword,
        Instant expiresAt,
        boolean mustChangePassword,
        String issuedByAdminId,
        String issuedByAdminName
) {
}
