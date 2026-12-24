package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;

public record AdminCreatorCouponResponse(
        String id,
        String code,
        String creatorUserId,
        String creatorName,
        String creatorPhone,
        BigDecimal discountAmount,
        Integer userLimit,
        long usedCount,
        BigDecimal earningPercent,
        boolean active
) {
}
