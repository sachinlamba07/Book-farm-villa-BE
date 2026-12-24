package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;

/** Friend applies a referral code at sign-up / before their first booking. */
public record ApplyReferralCodeRequest(
        @NotBlank(message = "Referral code is required")
        String code
) {
}
