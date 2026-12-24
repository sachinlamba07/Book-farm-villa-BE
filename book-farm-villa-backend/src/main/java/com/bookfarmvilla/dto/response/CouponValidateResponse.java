package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;

/**
 * Coupon check result. Discount applies after GST, so it does not reduce
 * the venue amount any earning percent is taken from. Validation alone
 * does not consume the coupon; redemption is recorded with the booking.
 */
public record CouponValidateResponse(
        boolean valid,
        String code,
        BigDecimal discountAmount,
        String message
) {
}
