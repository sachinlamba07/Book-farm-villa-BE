package com.bookfarmvilla.dto.response;

public record ListingReferrerResponse(
        String propertyId,
        String listingReferrerUserId,
        String listingReferrerPhone
) {
}
