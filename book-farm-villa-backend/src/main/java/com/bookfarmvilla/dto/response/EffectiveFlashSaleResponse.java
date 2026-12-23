package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record EffectiveFlashSaleResponse(
        String id,
        String name,
        BigDecimal discountPercentage,
        BigDecimal originalPrice,
        BigDecimal discountedPrice,
        BigDecimal amountSaved,
        Instant startsAt,
        Instant endsAt,
        Instant serverTime,
        boolean countdownVisible
) {
}
