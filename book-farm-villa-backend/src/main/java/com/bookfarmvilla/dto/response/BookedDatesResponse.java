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
 */
public record BookedDatesResponse(
        String propertyId,
        List<BookedRange> bookedRanges,
        List<LocalDate> bookedDates
) {

    public record BookedRange(
            LocalDate checkInDate,
            LocalDate checkOutDate
    ) {
    }
}
