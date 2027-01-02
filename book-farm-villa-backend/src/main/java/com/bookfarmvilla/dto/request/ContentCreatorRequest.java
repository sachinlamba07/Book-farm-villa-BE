package com.bookfarmvilla.dto.request;

import java.math.BigDecimal;

/**
 * Super Admin create / update request for a Content Creator (Promo Partner).
 * Update keeps code, mobile, and email locked once the coupon has been used.
 */
public record ContentCreatorRequest(
        String name,
        String mobile,
        String email,
        String instagramId,
        String facebookId,
        String couponCode,
        BigDecimal discountAmount,
        BigDecimal earningPercent,
        Integer userLimit,
        BigDecimal minVenueAmount,
        Boolean active
) {
}
