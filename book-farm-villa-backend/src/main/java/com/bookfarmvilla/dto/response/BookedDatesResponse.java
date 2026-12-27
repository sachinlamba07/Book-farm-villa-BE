package com.bookfarmvilla.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * Public calendar data for one property: only the booked date ranges, never
 * any customer detail. A range occupies the nights from {@code checkInDate}
 * up to but not including {@code checkOutDate} (check-out day is free for the
 * next guest, matching the 2:00 PM check-in / 11:00 AM check-out stay).
 * {@code bookedDates} is the same ranges flattened to individual occupied
 * nights, so the app calendar can mark dates without expanding ranges.
 * Partner-blocked dates (owner closed the venue) are merged into
 * {@code bookedDates} too, so every calendar - app and website - shows
 * them unavailable without a change; {@code blockedDates} lists them
 * separately so Partner Mode can tell its own blocks from real bookings.
 */
public record BookedDatesResponse(
        String propertyId,
        List<BookedRange> bookedRanges,
        List<LocalDate> bookedDates,
        List<LocalDate> blockedDates
) {

    /** Older callers/tests: no partner-blocked dates. */
    public BookedDatesResponse(String propertyId, List<BookedRange> bookedRanges,
                               List<LocalDate> bookedDates) {
        this(propertyId, bookedRanges, bookedDates, List.of());
    }

    public record BookedRange(
            LocalDate checkInDate,
            LocalDate checkOutDate
    ) {
    }
}
