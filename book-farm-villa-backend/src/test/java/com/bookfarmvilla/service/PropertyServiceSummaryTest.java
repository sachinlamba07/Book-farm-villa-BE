package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.PropertyDetailSummaryRow;
import com.bookfarmvilla.dto.response.PropertyImageResponse;
import com.bookfarmvilla.dto.response.PropertyResponse;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.AmenityRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PropertyServiceSummaryTest {

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private AmenityRepository amenityRepository;

    @Mock
    private FlashSaleService flashSaleService;

    @InjectMocks
    private PropertyService propertyService;

    @Test
    void returnsSummaryWithPrimaryImageAndRatingWhenPresent() {
        Instant now = Instant.parse("2026-12-24T10:00:00Z");
        PropertyDetailSummaryRow row = new PropertyDetailSummaryRow(
                "prop-1",
                "emerald-villa-delhi",
                "Emerald Villa",
                "Luxury villa",
                PropertyType.VILLA,
                "Chhatarpur, Delhi",
                "Delhi",
                28.5,
                77.2,
                new BigDecimal("25000"),
                new BigDecimal("40000"),
                30,
                ListingStatus.ACTIVE,
                4.7,
                12L,
                now,
                now
        );
        PropertyImageResponse primary = new PropertyImageResponse(
                "img-1",
                "https://res.cloudinary.com/demo/image/upload/v1/villa.jpg",
                true
        );

        when(propertyRepository.findDetailSummaryByIdentifier("emerald-villa-delhi"))
                .thenReturn(Optional.of(row));
        when(propertyRepository.findDetailSummaryPrimaryImage("prop-1", PageRequest.of(0, 1)))
                .thenReturn(List.of(primary));

        PropertyResponse response = propertyService.findDetailSummaryByIdentifier("emerald-villa-delhi");

        assertEquals("prop-1", response.id());
        assertEquals("emerald-villa-delhi", response.slug());
        assertEquals("Emerald Villa", response.title());
        assertEquals(ListingStatus.ACTIVE, response.status());
        assertEquals(4.7, response.averageRating());
        assertEquals(List.of(primary), response.images());
        assertEquals(Set.of(), response.amenities());
        assertNull(response.contactPhone());
        assertNull(response.flashSale());
        verify(propertyRepository).findDetailSummaryPrimaryImage("prop-1", PageRequest.of(0, 1));
    }

    @Test
    void omitsAverageRatingWhenCountIsZeroOrNullAndHandlesNoImages() {
        Instant now = Instant.parse("2026-12-24T10:00:00Z");
        PropertyDetailSummaryRow row = new PropertyDetailSummaryRow(
                "prop-2",
                "plain-farm-noida",
                "Plain Farm",
                null,
                PropertyType.FARMHOUSE,
                "Sector 150",
                "Noida",
                null,
                null,
                new BigDecimal("15000"),
                null,
                20,
                ListingStatus.ACTIVE,
                0.0,
                0L,
                now,
                now
        );

        when(propertyRepository.findDetailSummaryByIdentifier("plain-farm-noida"))
                .thenReturn(Optional.of(row));
        when(propertyRepository.findDetailSummaryPrimaryImage("prop-2", PageRequest.of(0, 1)))
                .thenReturn(List.of());

        PropertyResponse response = propertyService.findDetailSummaryByIdentifier("plain-farm-noida");

        assertNull(response.averageRating());
        assertEquals(List.of(), response.images());
    }

    @Test
    void throwsNotFoundWhenSummaryMissing() {
        when(propertyRepository.findDetailSummaryByIdentifier("missing-slug"))
                .thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> propertyService.findDetailSummaryByIdentifier("missing-slug")
        );
    }
}
