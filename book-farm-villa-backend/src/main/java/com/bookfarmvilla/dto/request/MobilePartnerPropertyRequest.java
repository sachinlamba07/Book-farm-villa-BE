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
 * Partner Mode add/edit property from the mobile app. The partner sends the
 * original property name; the public title (team code, e.g. "Farmhouse 1344")
 * is assigned by the backend and the original name stays admin-only.
 * Status is never accepted from the client: new submissions always go to
 * PENDING_APPROVAL (Waiting for Approval in the official Admin page).
 */
public record MobilePartnerPropertyRequest(
        @NotBlank(message = "Property name is required")
        @Size(max = 255, message = "Property name must be at most 255 characters")
        String originalPropertyName,

        String description,

        @NotNull(message = "Property type is required")
        PropertyType type,

        String address,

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

        @NotBlank(message = "Venue contact mobile is required")
        String contactPhone,

        @Size(max = 255, message = "Venue contact name must be at most 255 characters")
        String contactName,

        List<@NotBlank(message = "Amenity names must not be blank")
                @Size(max = 100, message = "Amenity names must be at most 100 characters") String> amenities,

        List<@NotBlank(message = "Image URLs must not be blank")
                @Size(max = 1024, message = "Image URLs must be at most 1024 characters") String> imageUrls
) {
}
