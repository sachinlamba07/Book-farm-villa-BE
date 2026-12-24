package com.bookfarmvilla.dto.response;

public record ApplyReferralCodeResponse(
        boolean applied,
        String referrerName,
        String message
) {
}
