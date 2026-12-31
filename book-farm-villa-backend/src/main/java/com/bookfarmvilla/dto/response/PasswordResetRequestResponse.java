package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.PasswordResetRequestStatus;

import java.time.Instant;

/**
 * Admin view of a Listing Partner forgot-password request.
 * Never includes password/hash or Aadhaar/Police Verification bytes.
 */
public record PasswordResetRequestResponse(
        String id,
        String userId,
        String name,
        String email,
        String mobile,
        PasswordResetRequestStatus status,
        Instant requestedAt,
        Instant processedAt,
        String processedByUserId,
        String processedByName,
        Instant tempPasswordExpiresAt
) {
}
