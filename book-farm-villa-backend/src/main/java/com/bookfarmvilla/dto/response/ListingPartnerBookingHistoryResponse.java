package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.BookingStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One booking on a property the listing partner listed, with their 1%
 * listing earning. {@code available} follows the existing listing
 * earning rule: pending until checkout/completion (+12 hours modelled),
 * a COMPLETED booking releases immediately, cancelled never available
 * (earning shown as zero for a cancelled booking).
 */
public record ListingPartnerBookingHistoryResponse(
        String bookingId,
        String propertyId,
        String propertyName,
        String propertyTitle,
        LocalDate bookingDate,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        BigDecimal venueAmount,
        BigDecimal earning,
        boolean available,
        BookingStatus status
) {
}
