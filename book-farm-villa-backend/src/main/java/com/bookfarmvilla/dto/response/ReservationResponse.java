package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;

import java.math.BigDecimal;

public record ReservationResponse(
        String bookingId,
        String bookingNumber,
        BigDecimal advanceAmount,
        BookingStatus status,
        PaymentStatus paymentStatus,
        String message
) {
}
