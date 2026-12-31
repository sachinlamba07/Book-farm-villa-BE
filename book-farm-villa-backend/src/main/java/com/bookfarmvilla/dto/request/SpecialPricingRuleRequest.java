package com.bookfarmvilla.dto.request;

import com.bookfarmvilla.entity.enums.SpecialPricingScope;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

public record SpecialPricingRuleRequest(
        @NotBlank(message = "Rule name is required")
        @Size(max = 255, message = "Rule name must be at most 255 characters")
        String name,

        @NotNull(message = "Start night date is required")
        LocalDate startNightDate,

        @NotNull(message = "End night date is required")
        LocalDate endNightDate,

        @NotNull(message = "Percentage increase is required")
        @DecimalMin(value = "0.0", inclusive = true, message = "Percentage increase must be 0 or greater")
        BigDecimal percentage,

        @NotNull(message = "Scope is required")
        SpecialPricingScope scope,

        Set<String> propertyIds,

        Boolean active,

        @Size(max = 2000, message = "Notes must be at most 2000 characters")
        String notes
) {
}
