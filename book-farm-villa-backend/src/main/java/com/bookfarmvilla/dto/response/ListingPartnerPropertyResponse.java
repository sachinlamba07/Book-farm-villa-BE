package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A property in the BFV Listing Partner app, shown only to the listing
 * partner who submitted it (they already know the original name, owner
 * and venue contact; customers never see these fields).
 */
public record ListingPartnerPropertyResponse(
        String id,
        String title,
        String originalPropertyName,
        String description,
        PropertyType type,
        String address,
        String area,
        String city,
        Double latitude,
        Double longitude,
        BigDecimal price,
        BigDecimal weekendPrice,
        Integer capacity,
        Integer minGuests,
        BigDecimal extraGuestPrice,
        Integer bedrooms,
        Boolean pricePerPlate,
        ListingStatus status,
        String photoUrl,
        List<String> imageUrls,
        List<String> amenities,
        String ownerName,
        String ownerMobile,
        String contactName,
        String contactMobile,
        Instant createdAt,
        String rejectionReason
) {
}
