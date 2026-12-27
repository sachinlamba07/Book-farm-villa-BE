package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Join the waitlist for one booked date, e.g. {"propertyId":"...","date":"2027-01-10"}. */
public record JoinWaitlistRequest(
        @NotBlank(message = "Property is required")
        String propertyId,

        @NotNull(message = "Date is required")
        LocalDate date
) {
}
