package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ContentCreatorBookingDetailResponse(
        String bookingId,
        String bookingNumber,
        String propertyName,
        LocalDate bookingDate,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        BigDecimal venueAmount,
        BigDecimal discountAmount,
        BigDecimal earningAmount,
        BookingStatus status,
        PaymentStatus paymentStatus,
        String earningStatus
) {
}
