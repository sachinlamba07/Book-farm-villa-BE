package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;

public record ReservationQuoteRequest(
        @NotBlank(message = "Property is required")
        String propertyId,

        @NotNull(message = "Check-in date is required")
        LocalDate checkInDate,

        @NotNull(message = "Check-out date is required")
        LocalDate checkOutDate,

        /** Optional: old website calls without guests keep the base price. */
        @Positive(message = "Guests must be positive")
        Integer guests,

        /** Optional creator coupon code. */
        String couponCode,
        String customerPhone,
        String customerEmail
) {
    public ReservationQuoteRequest(String propertyId, LocalDate checkInDate, LocalDate checkOutDate) {
        this(propertyId, checkInDate, checkOutDate, null, null, null, null);
    }

    public ReservationQuoteRequest(String propertyId, LocalDate checkInDate, LocalDate checkOutDate, Integer guests) {
        this(propertyId, checkInDate, checkOutDate, guests, null, null, null);
    }
}
