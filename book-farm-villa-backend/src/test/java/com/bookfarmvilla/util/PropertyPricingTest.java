package com.bookfarmvilla.util;

import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.PropertyType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PropertyPricingTest {

    private Property stay() {
        Property property = new Property();
        property.setType(PropertyType.FARMHOUSE);
        property.setStartingPrice(new BigDecimal("10000"));
        property.setWeekendPrice(new BigDecimal("14000"));
        property.setMinGuests(10);
        property.setExtraGuestPrice(new BigDecimal("500"));
        property.setCapacity(200);
        property.setPricePerPlate(false);
        return property;
    }

    @Test
    void weekdayExtraGuestsAddPerDay() {
        // Mon 28 Dec 2026, 31 guests: 10000 + (31-10) x 500 = 20500.
        assertEquals(0, new BigDecimal("20500").compareTo(PropertyPricing.venueAmount(
                stay(), LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 29), 31)));
    }

    @Test
    void weekendPriceAndExtraGuestsBothApply() {
        // Fri 1 Jan 2027, 12 guests: 14000 + 2 x 500 = 15000.
        assertEquals(0, new BigDecimal("15000").compareTo(PropertyPricing.venueAmount(
                stay(), LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 2), 12)));
    }

    @Test
    void mixedRangeSumsEachDayAtItsOwnPrice() {
        // Thu 31 Dec + Fri 1 Jan, minimum guests: 10000 + 14000.
        assertEquals(0, new BigDecimal("24000").compareTo(PropertyPricing.venueAmount(
                stay(), LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 2), 10)));
    }

    @Test
    void guestsNotSentKeepsOldBasePrice() {
        assertEquals(0, new BigDecimal("10000").compareTo(PropertyPricing.venueAmount(
                stay(), LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 29), null)));
    }

    @Test
    void blankWeekendPriceFallsBackToWeekday() {
        Property property = stay();
        property.setWeekendPrice(null);
        assertEquals(0, new BigDecimal("10000").compareTo(PropertyPricing.venueAmount(
                property, LocalDate.of(2027, 1, 2), LocalDate.of(2027, 1, 3), 10)));
    }

    @Test
    void gstAbove7500PerDayIs18PercentExtra() {
        // Screenshot case: venue Rs 10,000 for 1 day -> GST Rs 1,800,
        // customer total Rs 11,800 (advance 40% is on this total).
        assertEquals(18, PropertyPricing.gstRatePercent(stay(), new BigDecimal("10000"), 1));
        assertEquals(0, new BigDecimal("1800").compareTo(
                PropertyPricing.gstAmount(stay(), new BigDecimal("10000"), 1)));
    }

    @Test
    void gstAtOrBelow7500PerDayIs5Percent() {
        assertEquals(5, PropertyPricing.gstRatePercent(stay(), new BigDecimal("7500"), 1));
        assertEquals(0, new BigDecimal("375").compareTo(
                PropertyPricing.gstAmount(stay(), new BigDecimal("7500"), 1)));
        // Threshold is per day: Rs 14,000 over 2 days = Rs 7,000/day.
        assertEquals(5, PropertyPricing.gstRatePercent(stay(), new BigDecimal("14000"), 2));
        assertEquals(0, new BigDecimal("700").compareTo(
                PropertyPricing.gstAmount(stay(), new BigDecimal("14000"), 2)));
    }

    @Test
    void weddingLawnGstIsAlways18Percent() {
        Property lawn = new Property();
        lawn.setType(PropertyType.WEDDING_LAWN);
        lawn.setStartingPrice(new BigDecimal("800"));
        lawn.setPricePerPlate(true);
        assertEquals(18, PropertyPricing.gstRatePercent(lawn, new BigDecimal("80000"), 1));
        assertEquals(0, new BigDecimal("14400").compareTo(
                PropertyPricing.gstAmount(lawn, new BigDecimal("80000"), 1)));
    }

    @Test
    void weddingLawnChargesPerPlatePerGuest() {
        Property lawn = new Property();
        lawn.setType(PropertyType.WEDDING_LAWN);
        lawn.setStartingPrice(new BigDecimal("800"));
        lawn.setWeekendPrice(new BigDecimal("1000"));
        lawn.setCapacity(500);
        lawn.setPricePerPlate(true);
        // Fri, 100 guests x Rs 1000 plate.
        assertEquals(0, new BigDecimal("100000").compareTo(PropertyPricing.venueAmount(
                lawn, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 2), 100)));
        // Guests not sent: old website total (1 plate) does not change.
        assertEquals(0, new BigDecimal("800").compareTo(PropertyPricing.venueAmount(
                lawn, LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 29), null)));
    }
}
