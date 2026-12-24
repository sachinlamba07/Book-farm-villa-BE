package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.response.PropertyResponse;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.service.PropertyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PropertyControllerTest {

    @Mock
    private PropertyService propertyService;

    @InjectMocks
    private PropertyController propertyController;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void usesSummaryEndpointWhenViewIsSummaryAndStripsPhone() {
        PropertyResponse summary = sampleProperty("prop-1", ListingStatus.ACTIVE, "9999999999");
        when(propertyService.findDetailSummaryByIdentifier("prop-1")).thenReturn(summary);

        ResponseEntity<PropertyResponse> response = propertyController.getById("prop-1", "summary");

        assertEquals(200, response.getStatusCode().value());
        assertNull(response.getBody().contactPhone());
        verify(propertyService).findDetailSummaryByIdentifier("prop-1");
        verifyNoMoreInteractions(propertyService);
    }

    @Test
    void hidesInactiveSummaryFromAnonymousVisitors() {
        PropertyResponse inactive = sampleProperty("prop-2", ListingStatus.INACTIVE, "9999999999");
        when(propertyService.findDetailSummaryByIdentifier("prop-2")).thenReturn(inactive);

        assertThrows(
                ResourceNotFoundException.class,
                () -> propertyController.getById("prop-2", "summary")
        );
    }

    @Test
    void usesFullEndpointWhenViewIsOmitted() {
        PropertyResponse full = sampleProperty("prop-3", ListingStatus.ACTIVE, "8888888888");
        when(propertyService.findById("prop-3")).thenReturn(full);

        ResponseEntity<PropertyResponse> response = propertyController.getById("prop-3", null);

        assertEquals(200, response.getStatusCode().value());
        assertNull(response.getBody().contactPhone());
        verify(propertyService).findById("prop-3");
        verifyNoMoreInteractions(propertyService);
    }

    private PropertyResponse sampleProperty(String id, ListingStatus status, String phone) {
        Instant now = Instant.parse("2026-12-24T10:00:00Z");
        return new PropertyResponse(
                id,
                "slug-" + id,
                "Sample Property",
                "Desc",
                PropertyType.FARMHOUSE,
                "Delhi",
                "Delhi",
                28.5,
                77.2,
                new BigDecimal("10000"),
                new BigDecimal("20000"),
                20,
                phone,
                status,
                Set.of(),
                List.of(),
                4.5,
                now,
                now,
                null
        );
    }
}
