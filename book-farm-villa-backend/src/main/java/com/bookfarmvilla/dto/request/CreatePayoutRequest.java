package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Partner withdraws from their available balance. The destination is the
 * partner's saved payout details (snapshotted onto the request), never
 * supplied per-request, so a payout cannot be rerouted by a tampered body.
 */
public record CreatePayoutRequest(
        @NotNull(message = "Amount is required")
        @DecimalMin(value = "0.01", message = "Amount must be more than zero")
        BigDecimal amount,
        /** Must be LISTING or PROMO; validated strictly in PartnerMoneyService. */
        String source
) {
    /** Backwards-compatible constructor for tests verifying missing-source rejection. */
    public CreatePayoutRequest(BigDecimal amount) {
        this(amount, null);
    }
}
