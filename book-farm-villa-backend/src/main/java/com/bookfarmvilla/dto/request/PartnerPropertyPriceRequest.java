package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/**
 * Partner changes the price of their own property from Partner Mode.
 * price = weekday (Mon-Thu) price per day. weekendPrice = Fri-Sun price;
 * null or zero means the weekend price is the same as the weekday price.
 */
public record PartnerPropertyPriceRequest(
        @NotNull(message = "Price is required")
        @Positive(message = "Price must be more than zero")
        BigDecimal price,

        @PositiveOrZero(message = "Weekend price must be zero or positive")
        BigDecimal weekendPrice
) {
}
