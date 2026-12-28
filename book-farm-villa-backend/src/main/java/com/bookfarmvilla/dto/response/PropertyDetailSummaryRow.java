package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.Instant;

public record PropertyDetailSummaryRow(
        String id,
        String slug,
        String title,
        String description,
        PropertyType type,
        String address,
        String city,
        Double latitude,
        Double longitude,
        BigDecimal startingPrice,
        BigDecimal endingPrice,
        Integer capacity,
        ListingStatus status,
        Double ratingAverage,
        Long ratingCount,
        Instant createdAt,
        Instant modifiedAt,
        BigDecimal weekendPrice,
        Integer minGuests,
        BigDecimal extraGuestPrice,
        Boolean pricePerPlate,
        Integer bedrooms
) {
    public PropertyDetailSummaryRow(String id, String slug, String title, String description,
            PropertyType type, String address, String city, Double latitude, Double longitude,
            BigDecimal startingPrice, BigDecimal endingPrice, Integer capacity, ListingStatus status,
            Double ratingAverage, Long ratingCount, Instant createdAt, Instant modifiedAt) {
        this(id, slug, title, description, type, address, city, latitude, longitude,
                startingPrice, endingPrice, capacity, status, ratingAverage, ratingCount,
                createdAt, modifiedAt, null, null, null, null, null);
    }
}
