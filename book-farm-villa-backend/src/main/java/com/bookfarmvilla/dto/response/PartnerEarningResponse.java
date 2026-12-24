package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.BookingStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One booking's money split as the partner sees it, including the commission
 * deducted from their own booking. withdrawalAvailable/lockedAvailable are
 * computed at read time from the opens-at timestamps (and are both false for
 * a cancelled booking).
 */
public record PartnerEarningResponse(
        String id,
        String bookingId,
        String bookingNumber,
        String propertyId,
        String propertyTitle,
        BookingStatus bookingStatus,
        BigDecimal venueAmount,
        BigDecimal withdrawalShareAmount,
        BigDecimal commissionAmount,
        BigDecimal lockedAmount,
        Instant withdrawalOpensAt,
        Instant lockedOpensAt,
        boolean withdrawalAvailable,
        boolean lockedAvailable,
        Instant createdAt
) {
}
