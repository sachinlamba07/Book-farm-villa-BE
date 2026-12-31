package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record PricingSettingsRequest(
        @NotNull(message = "Default weekend percentage is required")
        @DecimalMin(value = "0.0", inclusive = true, message = "Default weekend percentage must be 0 or greater")
        BigDecimal defaultWeekendPercentage
) {
}
