package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public record PropertyV2Response(
                String id,
                String slug,
                String title,
                String originalPropertyName,
                String description,
                PropertyType type,
                String address,
                String city,
                Double latitude,
                Double longitude,
                java.math.BigDecimal startingPrice,
                java.math.BigDecimal endingPrice,
                Integer capacity,
                String contactPhone,
                ListingStatus status,
                Set<String> amenities,
                List<PropertyImageResponse> images,
                Double averageRating,
                Instant createdAt,
                Instant modifiedAt,
                EffectiveFlashSaleResponse flashSale,
                java.math.BigDecimal weekendPrice,
                Integer minGuests,
                java.math.BigDecimal extraGuestPrice,
                Boolean pricePerPlate,
                Integer bedrooms,
                java.math.BigDecimal weekendUpliftPercentage) {
        /** Previous 26-arg constructor kept so existing callers/tests do not break. */
        public PropertyV2Response(String id, String slug, String title, String originalPropertyName,
                        String description, PropertyType type, String address, String city,
                        Double latitude, Double longitude,
                        java.math.BigDecimal startingPrice, java.math.BigDecimal endingPrice,
                        Integer capacity, String contactPhone, ListingStatus status,
                        Set<String> amenities, List<PropertyImageResponse> images,
                        Double averageRating, Instant createdAt, Instant modifiedAt,
                        EffectiveFlashSaleResponse flashSale,
                        java.math.BigDecimal weekendPrice, Integer minGuests,
                        java.math.BigDecimal extraGuestPrice, Boolean pricePerPlate, Integer bedrooms) {
                this(id, slug, title, originalPropertyName, description, type, address, city,
                                latitude, longitude, startingPrice, endingPrice, capacity, contactPhone,
                                status, amenities, images, averageRating, createdAt, modifiedAt, flashSale,
                                weekendPrice, minGuests, extraGuestPrice, pricePerPlate, bedrooms, null);
        }
        /** Old shape kept so existing callers/tests do not break. */
        public PropertyV2Response(String id, String slug, String title, String originalPropertyName,
                        String description, PropertyType type, String address, String city,
                        Double latitude, Double longitude,
                        java.math.BigDecimal startingPrice, java.math.BigDecimal endingPrice,
                        Integer capacity, String contactPhone, ListingStatus status,
                        Set<String> amenities, List<PropertyImageResponse> images,
                        Double averageRating, Instant createdAt, Instant modifiedAt,
                        EffectiveFlashSaleResponse flashSale) {
                this(id, slug, title, originalPropertyName, description, type, address, city,
                                latitude, longitude, startingPrice, endingPrice, capacity, contactPhone,
                                status, amenities, images, averageRating, createdAt, modifiedAt, flashSale,
                                null, null, null, null, null, null);
        }
        /** Copy safe for anonymous visitors: no owner phone, no real property name. */
        public PropertyV2Response publicView() {
                return new PropertyV2Response(
                                id, slug, title, null, description, type, address, city, latitude, longitude,
                                startingPrice, endingPrice, capacity, null, status, amenities, images,
                                averageRating, createdAt, modifiedAt, flashSale,
                                weekendPrice, minGuests, extraGuestPrice, pricePerPlate, bedrooms,
                                weekendUpliftPercentage);
        }
}