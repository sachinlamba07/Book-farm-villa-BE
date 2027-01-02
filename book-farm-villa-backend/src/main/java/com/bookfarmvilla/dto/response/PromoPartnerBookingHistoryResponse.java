package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * GET /api/mobile/promo-partner/booking-history item.
 * propertyName is ALWAYS the customer-facing code title (never originalPropertyName).
 */
public record PromoPartnerBookingHistoryResponse(
        String bookingId,
        String propertyName,
        LocalDate bookingDate,
        BigDecimal venueAmount,
        BigDecimal discountAmount,
        BigDecimal earningAmount,
        String status
) {
}
