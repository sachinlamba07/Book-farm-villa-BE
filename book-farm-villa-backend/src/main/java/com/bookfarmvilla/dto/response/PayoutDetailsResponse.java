package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.PayoutMethod;

import java.time.Instant;

/**
 * Partner's saved payout destination, masked. configured=false (all other
 * fields null) when the partner has not saved payout details yet, so the app
 * can show the add-details form instead of handling a 404.
 */
public record PayoutDetailsResponse(
        boolean configured,
        PayoutMethod method,
        String accountHolderName,
        String maskedAccountNumber,
        String ifsc,
        String maskedUpiId,
        Instant modifiedAt
) {
}
