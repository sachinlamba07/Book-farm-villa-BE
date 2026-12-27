package com.bookfarmvilla.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * Partner calendar state for one own property: the dates the partner has
 * blocked (booked-by-customer dates come from the public booked-dates API).
 */
public record PartnerBlockedDatesResponse(
        String propertyId,
        List<LocalDate> blockedDates
) {
}
