package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordRequest(
        @NotBlank(message = "Email is required")
        String email,
        @NotBlank(message = "Mobile number is required")
        String mobile
) {
}
