package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;

public record ReservationQuoteResponse(
        String propertyId,
        String propertyTitle,
        PropertyType listingType,
        BigDecimal startingPrice,
        BigDecimal venueAmount,
        int gstRate,
        BigDecimal gstAmount,
        BigDecimal totalAmount,
        BigDecimal advanceAmount,
        long numberOfDays,
        String upiVpa,
        String payeeName
) {
}
