package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

public record MobileOtpVerifyRequest(
        @NotBlank(message = "Phone number is required")
        @Pattern(regexp = "^[6-9][0-9]{9}$", message = "Enter a valid 10-digit mobile number")
        String phone,

        @NotBlank(message = "OTP is required")
        String otp,

        String name,

        LocalDate dateOfBirth
) {
}
