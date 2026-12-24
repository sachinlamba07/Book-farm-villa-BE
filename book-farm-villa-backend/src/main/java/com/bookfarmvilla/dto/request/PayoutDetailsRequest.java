package com.bookfarmvilla.dto.request;

import com.bookfarmvilla.entity.enums.PayoutMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Partner's payout destination. BANK requires accountHolderName,
 * accountNumber and ifsc; UPI requires upiId. The per-method requirement is
 * checked in PartnerMoneyService so the error message names the missing
 * field.
 */
public record PayoutDetailsRequest(
        @NotNull(message = "Payout method is required")
        PayoutMethod method,

        @Size(max = 255, message = "Account holder name must be at most 255 characters")
        String accountHolderName,

        @Size(max = 34, message = "Account number must be at most 34 characters")
        String accountNumber,

        @Size(max = 11, message = "IFSC must be at most 11 characters")
        String ifsc,

        @Size(max = 255, message = "UPI id must be at most 255 characters")
        String upiId
) {
}
