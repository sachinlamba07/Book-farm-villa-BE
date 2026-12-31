package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CalendarPricesResponse(
        String propertyId,
        BigDecimal basePrice,
        BigDecimal effectiveWeekendPercentage,
        LocalDate from,
        LocalDate to,
        List<NightPriceResponse> days
) {
}
