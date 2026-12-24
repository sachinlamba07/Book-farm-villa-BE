package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Admin links an existing (old website) property to a partner login by
 * mobile number. The partner then sees the property in Partner Mode and
 * can update its calendar and price. If the number has never logged in,
 * a placeholder user is created and the partner's first OTP login with
 * the same number picks the property up.
 */
public record LinkPropertyOwnerRequest(
        @NotBlank(message = "Partner mobile number is required")
        @Size(max = 20, message = "Partner mobile number is too long")
        String partnerMobile,

        @Size(max = 255, message = "Partner name must be at most 255 characters")
        String partnerName
) {
}
