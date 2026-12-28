package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Customer-safe view of a booking for the mobile app. Internal fields from
 * BookingResponse (commission, GSTIN, internal notes, transaction reference)
 * are deliberately not exposed to customers.
 */
public record MobileBookingResponse(
        String id,
        String bookingNumber,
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
        BigDecimal discountAmount,
        BigDecimal gstAmount,
        String paymentMode,
        BookingStatus status,
        PaymentStatus paymentStatus,
        Instant partnerAcceptedAt,
        Instant partnerCheckinAt,
        Instant partnerCheckoutAt,
        Instant createdAt,
        Instant modifiedAt
) {
}
