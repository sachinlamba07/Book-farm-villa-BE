package com.bookfarmvilla.util;

import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * One venue-price rule everywhere (customer app, website quote, booking):
 * stay venues charge the weekday (Mon-Thu) / weekend (Fri-Sun) price for
 * the minimum guests, plus the extra-guest price for every guest above
 * the minimum, for each day. Wedding lawns (price per plate) charge
 * guests x plate price for each day. A blank weekend price means the
 * weekday price. Guests not sent (old website calls) means the minimum
 * guests (1 for per-plate), so the old base total does not change.
 */
public final class PropertyPricing {

    private PropertyPricing() {
    }

    public static boolean isPerPlate(Property property) {
        if (property.getPricePerPlate() != null) {
            return property.getPricePerPlate();
        }
        return property.getType() != null
                && property.getType().canonical() == PropertyType.WEDDING_LAWN;
    }

    public static int effectiveGuests(Property property, Integer guests) {
        if (guests != null) {
            return guests;
        }
        if (isPerPlate(property)) {
            return 1;
        }
        return property.getMinGuests() != null && property.getMinGuests() > 0
                ? property.getMinGuests() : 1;
    }

    public static BigDecimal venueAmount(Property property, LocalDate checkIn,
                                         LocalDate checkOut, Integer guests) {
        BigDecimal weekday = zeroIfNull(property.getStartingPrice());
        BigDecimal weekend = property.getWeekendPrice() != null
                && property.getWeekendPrice().signum() > 0
                ? property.getWeekendPrice() : weekday;
        int guestCount = effectiveGuests(property, guests);
        BigDecimal total = BigDecimal.ZERO;
        for (LocalDate date = checkIn; date.isBefore(checkOut); date = date.plusDays(1)) {
            DayOfWeek day = date.getDayOfWeek();
            boolean weekendDay = day == DayOfWeek.FRIDAY
                    || day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
            BigDecimal base = weekendDay ? weekend : weekday;
            if (isPerPlate(property)) {
                total = total.add(base.multiply(BigDecimal.valueOf(guestCount)));
            } else {
                int minGuests = property.getMinGuests() != null && property.getMinGuests() > 0
                        ? property.getMinGuests() : 1;
                int extraGuests = Math.max(0, guestCount - minGuests);
                BigDecimal extra = zeroIfNull(property.getExtraGuestPrice())
                        .multiply(BigDecimal.valueOf(extraGuests));
                total = total.add(base).add(extra);
            }
        }
        return total;
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
