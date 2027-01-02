package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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
        String payeeName,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int numberOfNights,
        BigDecimal baseTotal,
        BigDecimal peakUpliftTotal,
        BigDecimal grandTotal,
        BigDecimal balanceAmount,
        BigDecimal advancePercentage,
        BigDecimal advanceRounding,
        BigDecimal effectiveWeekendPercentage,
        String checkInTime,
        String checkOutTime,
        List<NightPriceResponse> nights,
        BigDecimal discountAmount,
        String couponCode,
        boolean couponApplied,
        String couponMessage
) {
    /** Backwards-compatible constructor for existing callers/tests. */
    public ReservationQuoteResponse(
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
            String payeeName,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int numberOfNights,
            BigDecimal baseTotal,
            BigDecimal peakUpliftTotal,
            BigDecimal grandTotal,
            BigDecimal balanceAmount,
            BigDecimal advancePercentage,
            BigDecimal advanceRounding,
            BigDecimal effectiveWeekendPercentage,
            String checkInTime,
            String checkOutTime,
            List<NightPriceResponse> nights
    ) {
        this(propertyId, propertyTitle, listingType, startingPrice, venueAmount, gstRate, gstAmount,
                totalAmount, advanceAmount, numberOfDays, upiVpa, payeeName, checkInDate, checkOutDate,
                numberOfNights, baseTotal, peakUpliftTotal, grandTotal, balanceAmount, advancePercentage,
                advanceRounding, effectiveWeekendPercentage, checkInTime, checkOutTime, nights,
                BigDecimal.ZERO, null, false, null);
    }
}
