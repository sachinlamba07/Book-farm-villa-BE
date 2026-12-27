package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.WaitlistStatus;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Waitlist entry for the admin list: the team reads this after cancelling
 * a booking and informs the customer manually (Phase 1, no automatic
 * push yet). Customer mobile is admin-only data, never sent to the app.
 */
public record AdminWaitlistEntryResponse(
        String id,
        String propertyId,
        String propertyCode,
        String propertyName,
        LocalDate date,
        WaitlistStatus status,
        String customerName,
        String customerMobile,
        Instant createdAt
) {
}
