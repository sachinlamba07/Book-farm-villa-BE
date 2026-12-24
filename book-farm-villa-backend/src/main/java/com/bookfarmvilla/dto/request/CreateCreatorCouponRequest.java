package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

/**
 * Admin creates a creator coupon. discountAmount defaults to Rs 1000 and
 * earningPercent to 2 when omitted. creatorUserId is optional when the
 * creator has not signed up yet (name + mobile identify them; the earning
 * resolves the user by mobile at booking time). userLimit caps how many
 * customers may redeem; null = no cap.
 */
public record CreateCreatorCouponRequest(
        @NotBlank(message = "Coupon code is required")
        String code,

        String creatorUserId,

        @NotBlank(message = "Creator name is required")
        String creatorName,

        @NotBlank(message = "Creator mobile is required")
        String creatorPhone,

        BigDecimal discountAmount,

        Integer userLimit,

        BigDecimal earningPercent
) {
}
