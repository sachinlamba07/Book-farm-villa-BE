package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.SpecialPricingScope;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public record SpecialPricingRuleResponse(
        String id,
        String name,
        LocalDate startNightDate,
        LocalDate endNightDate,
        BigDecimal percentage,
        SpecialPricingScope scope,
        Set<String> propertyIds,
        List<String> propertyNames,
        boolean active,
        String notes,
        String createdBy,
        String updatedBy,
        Instant createdAt,
        Instant modifiedAt
) {
}
