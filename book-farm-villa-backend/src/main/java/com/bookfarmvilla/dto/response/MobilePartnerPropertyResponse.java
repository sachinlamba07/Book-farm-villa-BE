package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Partner's own property in the mobile app, scoped to the logged-in owner.
 * The original property name and venue contact are included so the owner's
 * Edit form reopens filled; public/customer APIs still never expose them.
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
        String originalPropertyName,
        String contactName,
        String contactPhone,
        ListingStatus status,
        Double ratingAverage,
        Long ratingCount,
        Instant createdAt,
        Instant modifiedAt,
        Integer minGuests,
        BigDecimal extraGuestPrice,
        Boolean pricePerPlate,
        Integer bedrooms,
        String rejectionReason
) {
    /** Old shape kept so existing callers/tests do not break. */
    public MobilePartnerPropertyResponse(String id, String slug, String title, PropertyType type,
            String city, String address, BigDecimal startingPrice, BigDecimal endingPrice,
            BigDecimal weekendPrice, Integer capacity, String originalPropertyName,
            String contactName, String contactPhone, ListingStatus status, Double ratingAverage,
            Long ratingCount, Instant createdAt, Instant modifiedAt) {
        this(id, slug, title, type, city, address, startingPrice, endingPrice, weekendPrice,
                capacity, originalPropertyName, contactName, contactPhone, status, ratingAverage,
                ratingCount, createdAt, modifiedAt, null, null, null, null, null);
    }
}
