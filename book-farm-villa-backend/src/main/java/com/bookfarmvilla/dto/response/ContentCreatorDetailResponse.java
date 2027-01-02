package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ContentCreatorDetailResponse(
        String id,
        String userId,
        String name,
        String mobile,
        String email,
        String instagramId,
        String facebookId,
        String couponCode,
        BigDecimal discountAmount,
        BigDecimal earningPercent,
        long usedCount,
        Integer userLimit,
        BigDecimal minVenueAmount,
        boolean active,
        boolean mustChangePassword,
        boolean identityLocked,
        BigDecimal totalEarning,
        BigDecimal lockedAmount,
        BigDecimal availableAmount,
        BigDecimal withdrawnAmount,
        BigDecimal pendingPayoutAmount,
        BigDecimal remainingBalance,
        int totalBookings,
        Instant createdAt,
        List<ContentCreatorBookingDetailResponse> bookings
) {
}
