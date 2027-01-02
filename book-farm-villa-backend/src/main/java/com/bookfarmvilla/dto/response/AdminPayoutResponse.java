package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.PayoutMethod;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.entity.enums.PayoutStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Payout request for the admin queue. This is the ONLY DTO carrying the full
 * account number / UPI id, because the admin needs them to actually send
 * the money; partner-facing DTOs mask them.
 */
public record AdminPayoutResponse(
        String id,
        String userId,
        String userName,
        String userPhone,
        BigDecimal amount,
        PayoutMethod method,
        String accountHolderName,
        String accountNumber,
        String ifsc,
        String upiId,
        PayoutStatus status,
        PayoutSource source,
        String remark,
        String processedByUserId,
        Instant processedAt,
        Instant createdAt,
        Instant modifiedAt
) {
}
