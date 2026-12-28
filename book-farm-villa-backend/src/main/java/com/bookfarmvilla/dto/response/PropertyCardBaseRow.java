package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;

public record PropertyCardBaseRow(
        String id,
        String slug,
        String title,
        PropertyType type,
        Double latitude,
        Double longitude,
        String city,
        String address,
        Integer capacity,
        BigDecimal startingPrice,
        BigDecimal endingPrice,
        Double ratingAverage,
        Long ratingCount,
        BigDecimal weekendPrice,
        Integer minGuests,
        BigDecimal extraGuestPrice,
        Boolean pricePerPlate,
        Integer bedrooms
) {
    public PropertyCardBaseRow(String id, String slug, String title, PropertyType type,
            Double latitude, Double longitude, String city, String address, Integer capacity,
            BigDecimal startingPrice, BigDecimal endingPrice, Double ratingAverage, Long ratingCount) {
        this(id, slug, title, type, latitude, longitude, city, address, capacity,
                startingPrice, endingPrice, ratingAverage, ratingCount,
                null, null, null, null, null);
    }
}
