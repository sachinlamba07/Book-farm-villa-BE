package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record PeakPricingQuoteResponse(
        String propertyId,
        String propertyTitle,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int numberOfNights,
        BigDecimal basePrice,
        BigDecimal effectiveWeekendPercentage,
        List<NightPriceResponse> nights,
        BigDecimal baseTotal,
        BigDecimal peakUpliftTotal,
        BigDecimal grandTotal,
        BigDecimal advancePercentage,
        BigDecimal advanceRounding,
        BigDecimal advanceAmount,
        BigDecimal balanceAmount,
        String checkInTime,
        String checkOutTime
) {
}
