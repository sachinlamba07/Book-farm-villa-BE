package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.FlashSaleScope;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

public record FlashSaleResponse(
        String id,
        String name,
        BigDecimal discountPercentage,
        FlashSaleScope scope,
        Set<String> propertyIds,
        Instant startsAt,
        Instant endsAt,
        boolean countdownVisible,
        boolean enabled,
        String status,
        Instant serverTime,
        Instant createdAt,
        Instant modifiedAt
) {
}
