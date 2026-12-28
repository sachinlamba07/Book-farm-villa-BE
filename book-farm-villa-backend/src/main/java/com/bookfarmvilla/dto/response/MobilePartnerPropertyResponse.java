package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Partner's own property in the mobile app, scoped to the logged-in owner.
 * ALL saved data (description, amenities, photos, location, area, original
 * name, venue contact) is included so a linked old website property opens
 * in the owner's Edit form fully filled - nothing blank, nothing wiped on
 * save. Public/customer APIs still never expose original name/contact.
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
        String rejectionReason,
        String description,
        String area,
        Double latitude,
        Double longitude,
        List<String> amenities,
        List<String> imageUrls,
        String ownerName,
        String ownerMobile
) {
    /** Old shape kept so existing callers/tests do not break. */
    public MobilePartnerPropertyResponse(String id, String slug, String title, PropertyType type,
            String city, String address, BigDecimal startingPrice, BigDecimal endingPrice,
            BigDecimal weekendPrice, Integer capacity, String originalPropertyName,
            String contactName, String contactPhone, ListingStatus status, Double ratingAverage,
            Long ratingCount, Instant createdAt, Instant modifiedAt) {
        this(id, slug, title, type, city, address, startingPrice, endingPrice, weekendPrice,
                capacity, originalPropertyName, contactName, contactPhone, status, ratingAverage,
                ratingCount, createdAt, modifiedAt, null, null, null, null, null,
                null, null, null, null, List.of(), List.of(), null, null);
    }
}
