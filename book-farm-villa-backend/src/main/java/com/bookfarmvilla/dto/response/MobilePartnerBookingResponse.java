package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Booking on the partner's own property. Customer name/phone are included so
 * the partner can host the guest. Commission/earning fields and internal
 * notes are deliberately excluded until the money-system slice defines what
 * a partner sees.
 */
public record MobilePartnerBookingResponse(
        String id,
        String bookingNumber,
        String customerName,
        String customerPhone,
        String propertyId,
        String propertyTitle,
        PropertyType listingType,
        LocalDate bookingDate,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        LocalTime startTime,
        LocalTime endTime,
        BigDecimal amount,
        BigDecimal advanceAmount,
        BigDecimal balanceAmount,
        BigDecimal venueAmount,
        int gstRate,
        BigDecimal gstAmount,
        BookingStatus status,
        PaymentStatus paymentStatus,
        Instant partnerAcceptedAt,
        Instant partnerCheckinAt,
        Instant partnerCheckoutAt,
        Instant createdAt,
        Instant modifiedAt
) {
}
