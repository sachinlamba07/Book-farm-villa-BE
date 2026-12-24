package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;

/** Check a creator coupon before booking. Validation does not redeem it. */
public record ValidateCouponRequest(
        @NotBlank(message = "Coupon code is required")
        String code
) {
}
