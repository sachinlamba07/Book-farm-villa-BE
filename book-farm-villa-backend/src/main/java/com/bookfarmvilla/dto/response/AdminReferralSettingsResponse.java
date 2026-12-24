package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;

public record AdminReferralSettingsResponse(
        String userId,
        String code,
        int referralLimit,
        boolean unlimited,
        boolean creator,
        BigDecimal earningPercent,
        long joinedCount
) {
}
