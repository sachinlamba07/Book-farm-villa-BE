package com.bookfarmvilla.dto.request;

import com.bookfarmvilla.entity.enums.FlashSaleScope;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

public record FlashSaleRequest(
        @NotBlank(message = "Offer name is required")
        String name,

        @NotNull(message = "Discount percentage is required")
        @DecimalMin(value = "0.01", message = "Discount percentage must be greater than zero")
        @DecimalMax(value = "100", message = "Discount percentage cannot exceed 100")
        BigDecimal discountPercentage,

        @NotNull(message = "Offer scope is required")
        FlashSaleScope scope,

        Set<String> propertyIds,

        @NotNull(message = "Start time is required")
        Instant startsAt,

        @NotNull(message = "Expiry time is required")
        Instant endsAt,

        Boolean countdownVisible,

        Boolean enabled
) {
}
