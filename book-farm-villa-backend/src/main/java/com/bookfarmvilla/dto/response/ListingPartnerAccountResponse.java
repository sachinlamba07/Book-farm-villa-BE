package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.Role;

import java.time.Instant;

/** Listing partner account as shown in Admin. Never includes the password
 * or the Aadhaar image (admin fetches that separately, admin-only). */
public record ListingPartnerAccountResponse(
        String id,
        String name,
        String email,
        String mobile,
        Role role,
        boolean closed,
        boolean active,
        String approvalStatus,
        boolean waiting,
        boolean aadhaarUploaded,
        boolean aadhaarBackUploaded,
        boolean policeVerificationUploaded,
        /** Profile photo data URI for admin face-match; null if none. */
        String profilePhoto,
        Instant createdAt
) {
}
