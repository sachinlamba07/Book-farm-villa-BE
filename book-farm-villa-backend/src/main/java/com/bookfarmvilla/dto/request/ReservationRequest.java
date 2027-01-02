package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ReservationRequest(
        @NotBlank(message = "Property is required")
        String propertyId,

        @NotBlank(message = "Customer name is required")
        @Size(max = 120, message = "Customer name must be 120 characters or fewer")
        String customerName,

        @NotBlank(message = "Phone number is required")
        @Pattern(regexp = "^[0-9+() -]{8,20}$", message = "Enter a valid phone number")
        String customerPhone,

        @NotBlank(message = "Transaction reference is required")
        @Size(min = 6, max = 120, message = "Transaction reference must be 6 to 120 characters")
        String transactionReference,

        @NotNull(message = "Check-in date is required")
        LocalDate checkInDate,

        @NotNull(message = "Check-out date is required")
        LocalDate checkOutDate,

        /** Optional: old website calls without guests keep the base price. */
        @Positive(message = "Guests must be positive")
        Integer guests,

        /** Optional customer email (used for coupon self-use & one-use checks). */
        String customerEmail,

        /** Optional creator coupon code (discount is ALWAYS recalculated server-side). */
        String couponCode
) {
    public ReservationRequest(String propertyId, String customerName, String customerPhone,
            String transactionReference, LocalDate checkInDate, LocalDate checkOutDate) {
        this(propertyId, customerName, customerPhone, transactionReference,
                checkInDate, checkOutDate, null, null, null);
    }

    public ReservationRequest(String propertyId, String customerName, String customerPhone,
            String transactionReference, LocalDate checkInDate, LocalDate checkOutDate, Integer guests) {
        this(propertyId, customerName, customerPhone, transactionReference,
                checkInDate, checkOutDate, guests, null, null);
    }
}
