package com.bookfarmvilla.dto.request;

import com.bookfarmvilla.entity.enums.PropertyType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * BFV Listing Partner app: submit a property for the team to approve.
 * The listing partner sends the original property name; the public title
 * (team code) is assigned by the backend and the original name stays
 * admin-only for customers. Status is never accepted from the client:
 * new submissions always go to PENDING_APPROVAL. Owner and venue contact
 * are separate people/numbers; the submitter is auto-attached as the
 * listing referrer (1% on every booking).
 */
public record ListingPartnerPropertyRequest(
        @NotBlank(message = "Property name is required")
        @Size(max = 255, message = "Property name must be at most 255 characters")
        String originalPropertyName,

        String description,

        @NotNull(message = "Property type is required")
        PropertyType type,

        String address,

        String area,

        @NotBlank(message = "City is required")
        String city,

        Double latitude,

        Double longitude,

        @PositiveOrZero(message = "Price must be zero or positive")
        BigDecimal price,

        @PositiveOrZero(message = "Weekend price must be zero or positive")
        BigDecimal weekendPrice,

        @Positive(message = "Capacity must be positive")
        Integer capacity,

        @Positive(message = "Minimum guests must be positive")
        Integer minGuests,

        @PositiveOrZero(message = "Extra guest price must be zero or positive")
        BigDecimal extraGuestPrice,

        @PositiveOrZero(message = "Bedrooms must be zero or positive")
        Integer bedrooms,

        /** Null = derive from type (per plate for wedding lawns). */
        Boolean pricePerPlate,

        String ownerName,

        @NotBlank(message = "Owner mobile is required")
        String ownerMobile,

        String contactName,

        String contactMobile,

        List<@NotBlank(message = "Amenity names must not be blank")
                @Size(max = 100, message = "Amenity names must be at most 100 characters") String> amenities,

        List<@NotBlank(message = "Image URLs must not be blank")
                @Size(max = 1024, message = "Image URLs must be at most 1024 characters") String> imageUrls
) {
}
