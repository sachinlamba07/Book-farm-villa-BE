package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;

/**
 * Public coupon validation response. NEVER includes creator earning percent,
 * creator personal contact info, or original property names.
 */
public record PublicCouponValidateResponse(
        boolean valid,
        String code,
        BigDecimal discountAmount,
        BigDecimal totalBeforeDiscount,
        BigDecimal totalAfterDiscount,
        BigDecimal advanceAmount,
        BigDecimal balanceAmount,
        String message
) {
}
