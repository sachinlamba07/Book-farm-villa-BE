package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record NightPriceResponse(
        LocalDate date,
        String dayOfWeek,
        BigDecimal basePrice,
        BigDecimal appliedPercentage,
        List<String> reasons,
        BigDecimal upliftAmount,
        BigDecimal finalPrice,
        boolean isPeak
) {
}
