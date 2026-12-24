package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;

/**
 * Partner money summary plus a page of earnings.
 *
 * availableBalance = unlocked earning parts minus REQUESTED and PAID
 * payouts (FAILED payouts return their amount). lockedBalance = earning
 * parts whose opens-at time has not arrived yet. Cancelled bookings'
 * earnings count towards neither.
 */
public record PartnerEarningsResponse(
        BigDecimal availableBalance,
        BigDecimal lockedBalance,
        BigDecimal paidOutAmount,
        BigDecimal pendingPayoutAmount,
        BigDecimal totalEarningAmount,
        BigDecimal totalCommissionAmount,
        PageResponse<PartnerEarningResponse> earnings
) {
}
