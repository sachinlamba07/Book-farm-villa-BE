package com.bookfarmvilla.dto.response;

public record MobileOtpResponse(
        String message,
        long expiresInSeconds,
        boolean demoMode
) {
}
