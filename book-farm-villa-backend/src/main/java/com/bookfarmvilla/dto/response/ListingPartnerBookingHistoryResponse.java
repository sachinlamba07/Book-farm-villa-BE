package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One booking on a property the listing partner listed, with their 1%
 * listing earning. {@code available} follows the existing listing
 * earning rule: pending until the Check-out tap (opens immediately)
 * or booking date + 36 hours. The 1% earning exists only when the booking
 * is PAID or PARTIALLY_PAID: an UNPAID booking earns nothing yet, and
 * a CANCELLED or REFUNDED booking earns nothing (earning zero, never
 * available) so the app can show it as Cancelled/Unpaid with no amount.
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
        BookingStatus status,
        PaymentStatus paymentStatus
) {
}
