package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Public coupon validation request (website Reserve flow).
 * When propertyId + checkInDate + checkOutDate are supplied, the server
 * recomputes venueAmount strictly from PeakPricingService and ignores any
 * client-sent venueAmount.
 */
public record PublicCouponValidateRequest(
        @NotBlank(message = "Coupon code is required")
        String code,
        String propertyId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        Integer guests,
        BigDecimal venueAmount,
        BigDecimal gstAmount,
        String customerPhone,
        String customerEmail
) {
}
