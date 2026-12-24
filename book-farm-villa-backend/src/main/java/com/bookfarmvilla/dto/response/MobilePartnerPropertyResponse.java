package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Partner's own property in the mobile app. The original property name is
 * deliberately not included (team-only field); the public title is shown.
 */
public record MobilePartnerPropertyResponse(
        String id,
        String slug,
        String title,
        PropertyType type,
        String city,
        String address,
        BigDecimal startingPrice,
        BigDecimal endingPrice,
        BigDecimal weekendPrice,
        Integer capacity,
        String contactPhone,
        ListingStatus status,
        Double ratingAverage,
        Long ratingCount,
        Instant createdAt,
        Instant modifiedAt
) {
}
