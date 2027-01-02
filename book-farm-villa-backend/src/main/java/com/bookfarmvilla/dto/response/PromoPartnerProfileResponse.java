package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;

/**
 * GET /api/mobile/promo-partner/profile — exact field names required by app.
 */
public record PromoPartnerProfileResponse(
        String name,
        String mobile,
        String email,
        String instagramId,
        String facebookId,
        String couponCode,
        BigDecimal discountAmount,
        BigDecimal earningPercent,
        boolean mustChangePassword
) {
}
