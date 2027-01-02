package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;

/**
 * GET /api/mobile/promo-partner/earnings — exact field names required by app.
 */
public record PromoPartnerEarningsResponse(
        BigDecimal lockedAmount,
        BigDecimal availableAmount,
        BigDecimal totalEarning,
        BigDecimal withdrawnAmount,
        int totalBookings,
        long couponUsedCount,
        Integer couponLimit
) {
}
