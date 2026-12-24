package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.ListingStatus;

import java.math.BigDecimal;

/** Admin view of a property and the partner login linked to it (if any). */
public record AdminPropertyOwnerResponse(
        String id,
        String title,
        String city,
        ListingStatus status,
        BigDecimal startingPrice,
        BigDecimal weekendPrice,
        String ownerUserId,
        String ownerName,
        String ownerMobile
) {
}
