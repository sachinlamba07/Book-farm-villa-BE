package com.bookfarmvilla.util;

import com.bookfarmvilla.entity.enums.PropertyType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PropertyCodeTest {

    @Test
    void bedroomSuffixTitleStillCountsAsItsCode() {
        // Regression: the old digits-at-the-end reading missed every
        // "(4BHK)" title, so the next farmhouse was handed a code that
        // was already registered.
        assertEquals("Farmhouse 1344", PropertyCode.nextTitle(
                PropertyType.FARMHOUSE,
                List.of("Farmhouse 1329", "Farmhouse 1343 (2BHK)", "Farmhouse 1342 (4BHK)"),
                List.of()));
    }

    @Test
    void everyLiveTitleShapeParsesToTheSameCode() {
        assertEquals(new PropertyCode.Code(PropertyType.FARMHOUSE, 1335),
                PropertyCode.parseTitle("Farmhouse 1335 (4BHK)").orElseThrow());
        assertEquals(new PropertyCode.Code(PropertyType.FARMHOUSE, 1333),
                PropertyCode.parseTitle("Farmhouse 1333(5BHK)").orElseThrow());
        assertEquals(new PropertyCode.Code(PropertyType.FARMHOUSE, 1310),
                PropertyCode.parseTitle("Farmhouse (1310)").orElseThrow());
        assertEquals(new PropertyCode.Code(PropertyType.HOLIDAY_HOME, 102),
                PropertyCode.parseTitle("HH 102 (3BHK)").orElseThrow());
        assertEquals(new PropertyCode.Code(PropertyType.VILLA, 2201),
                PropertyCode.parseTitle("Villa 2201 (7BHK)").orElseThrow());
        assertEquals(new PropertyCode.Code(PropertyType.WEDDING_LAWN, 3204),
                PropertyCode.parseTitle("Wedding Lawn(3204)").orElseThrow());
        assertEquals(new PropertyCode.Code(PropertyType.WEDDING_LAWN, 3203),
                PropertyCode.parseTitle("Wedding lawn (3203)").orElseThrow());
    }

    @Test
    void bedroomCountAloneIsNotACode() {
        assertTrue(PropertyCode.parseTitle("Farmhouse 4BHK").isEmpty());
        assertTrue(PropertyCode.parseTitle("Farmhouse (4BHK)").isEmpty());
        assertTrue(PropertyCode.parseTitle("Luxury Farm House").isEmpty());
        assertTrue(PropertyCode.parseSlug("farmhouse-4bhk-gurugram").isEmpty());
    }

    @Test
    void slugCountsWhenTitleCarriesNoCode() {
        assertEquals("Farmhouse 1344", PropertyCode.nextTitle(
                PropertyType.FARMHOUSE,
                List.of("Luxury Farm"),
                List.of("farmhouse-1343-2bhk-faridabad")));
        assertEquals(new PropertyCode.Code(PropertyType.WEDDING_LAWN, 3204),
                PropertyCode.parseSlug("wedding-lawn-3204-gurugram").orElseThrow());
    }

    @Test
    void eachSeriesContinuesFromItsOwnRange() {
        assertEquals("HH 103", PropertyCode.nextTitle(
                PropertyType.HOLIDAY_HOME,
                List.of("HH 101 (2BHK)", "HH 102 (3BHK)"), List.of()));
        assertEquals("Villa 2202", PropertyCode.nextTitle(
                PropertyType.VILLA,
                List.of("Villa 2201 (7BHK)"), List.of()));
        assertEquals("Wedding Lawn 3205", PropertyCode.nextTitle(
                PropertyType.WEDDING_LAWN,
                List.of("Wedding lawn (3201)", "Wedding Lawn(3204)"), List.of()));
        assertEquals("Farmhouse 1310", PropertyCode.nextTitle(
                PropertyType.FARMHOUSE, List.of(), List.of()));
    }
}
