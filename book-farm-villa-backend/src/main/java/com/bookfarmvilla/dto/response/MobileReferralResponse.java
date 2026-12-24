package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;

/**
 * Own Refer &amp; Earn summary. pending = earned but booking not yet
 * completed/checked out; available = released (gross, before any payout
 * request deducts from the shared payout balance). Listing income (1%
 * on every booking of properties this user listed) is shown separately
 * and is included in the pending/available/total amounts.
 * remainingSlots is null when unlimited.
 */
public record MobileReferralResponse(
        String code,
        int referralLimit,
        boolean unlimited,
        boolean creator,
        BigDecimal earningPercent,
        long joinedCount,
        Long remainingSlots,
        BigDecimal pendingAmount,
        BigDecimal availableAmount,
        BigDecimal totalEarningAmount,
        BigDecimal listingPendingAmount,
        BigDecimal listingAvailableAmount,
        BigDecimal listingTotalAmount
) {
}
