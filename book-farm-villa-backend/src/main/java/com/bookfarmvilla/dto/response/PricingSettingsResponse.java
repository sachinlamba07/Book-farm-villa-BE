package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record PricingSettingsResponse(
        BigDecimal defaultWeekendPercentage,
        BigDecimal advancePercentage,
        BigDecimal advanceRounding,
        String updatedBy,
        Instant updatedAt
) {
}
