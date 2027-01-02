package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record ContentCreatorSummaryResponse(
        String id,
        String userId,
        String name,
        String mobile,
        String email,
        String instagramId,
        String facebookId,
        String couponCode,
        BigDecimal discountAmount,
        BigDecimal earningPercent,
        long usedCount,
        Integer userLimit,
        BigDecimal minVenueAmount,
        BigDecimal totalEarning,
        boolean active,
        boolean mustChangePassword,
        Instant createdAt
) {
}
