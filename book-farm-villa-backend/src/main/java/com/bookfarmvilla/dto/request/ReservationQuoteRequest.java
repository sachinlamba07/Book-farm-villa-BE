package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;

public record ReservationQuoteRequest(
        @NotBlank(message = "Property is required")
        String propertyId
) {
}
