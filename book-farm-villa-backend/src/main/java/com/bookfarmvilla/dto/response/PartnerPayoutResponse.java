package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.PayoutMethod;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.entity.enums.PayoutStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Partner's own payout request. Account number / UPI id are masked
 * (last 4 digits only); the full values exist only in the admin DTO.
 */
public record PartnerPayoutResponse(
        String id,
        BigDecimal amount,
        PayoutMethod method,
        String accountHolderName,
        String maskedAccountNumber,
        String ifsc,
        String maskedUpiId,
        PayoutStatus status,
        PayoutSource source,
        String remark,
        Instant processedAt,
        Instant createdAt,
        Instant modifiedAt
) {
}
