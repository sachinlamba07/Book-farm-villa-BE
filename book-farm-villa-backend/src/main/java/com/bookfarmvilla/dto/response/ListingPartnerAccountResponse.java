package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.Role;

import java.time.Instant;

/** Listing partner account as shown in Admin. Never includes the password. */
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
        Instant createdAt
) {
}
