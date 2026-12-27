package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Partner blocks one date of their own property from Partner Mode. */
public record PartnerBlockDateRequest(
        @NotNull(message = "Date is required")
        LocalDate date
) {
}
