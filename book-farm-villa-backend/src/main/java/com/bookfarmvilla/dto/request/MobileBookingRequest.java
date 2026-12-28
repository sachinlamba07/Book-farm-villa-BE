package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Mobile app booking request. Customer name/phone are deliberately NOT taken
 * from the client: they come from the logged-in user (JWT), so a booking can
 * never be created in someone else's name. Pricing is not taken from the
 * client either - ReservationService computes it from the property, exactly
 * like the website reservation flow.
 */
public record MobileBookingRequest(
        @NotBlank(message = "Property is required")
        String propertyId,

        @NotBlank(message = "Transaction reference is required")
        @Size(min = 6, max = 120, message = "Transaction reference must be 6 to 120 characters")
        String transactionReference,

        @NotNull(message = "Check-in date is required")
        LocalDate checkInDate,

        @NotNull(message = "Check-out date is required")
        LocalDate checkOutDate,

        /** Guests chosen in the app; price is still computed on the server. */
        @Positive(message = "Guests must be positive")
        Integer guests
) {
    public MobileBookingRequest(String propertyId, String transactionReference,
            LocalDate checkInDate, LocalDate checkOutDate) {
        this(propertyId, transactionReference, checkInDate, checkOutDate, null);
    }
}
