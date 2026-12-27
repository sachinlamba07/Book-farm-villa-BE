package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.WaitlistStatus;

import java.time.Instant;
import java.time.LocalDate;

/** Own waitlist entry as shown in the customer app. */
public record WaitlistEntryResponse(
        String id,
        String propertyId,
        LocalDate date,
        WaitlistStatus status,
        Instant createdAt
) {
}
