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
        BigDecimal venueAmount,
        int gstRate,
        BigDecimal gstAmount,
        String paymentMode,
        BookingStatus status,
        PaymentStatus paymentStatus,
        Instant partnerAcceptedAt,
        Instant partnerCheckinAt,
        Instant partnerCheckoutAt,
        // Venue contact is revealed only to the booking's own customer,
        // only for a CONFIRMED booking, and only from 24 hours before
        // check-in (2:00 PM IST on the check-in date) until check-out.
        // Outside that window both fields are null, so the number can
        // never leak early through the booking API.
        String venueContactName,
        String venueContactPhone,
        Instant createdAt,
        Instant modifiedAt
) {
}
