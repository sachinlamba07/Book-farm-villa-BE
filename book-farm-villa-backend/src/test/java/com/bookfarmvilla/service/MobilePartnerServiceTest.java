package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.MobilePartnerBookingResponse;
import com.bookfarmvilla.dto.response.MobilePartnerPropertyResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MobilePartnerServiceTest {

    private static final String PARTNER_ID = "partner-1";
    private static final String OTHER_PARTNER_ID = "partner-2";

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private BookingRepository bookingRepository;

    @InjectMocks
    private MobilePartnerService service;

    @Test
    void propertiesAreScopedToLoggedInPartner() {
        Pageable pageable = PageRequest.of(0, 20);
        when(propertyRepository.findByOwnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(property()), pageable, 1));

        PageResponse<MobilePartnerPropertyResponse> response =
                service.listOwnProperties(PARTNER_ID, pageable);

        assertEquals(1, response.totalElements());
        assertEquals("property-1", response.content().get(0).id());
        verify(propertyRepository).findByOwnerUserId(PARTNER_ID, pageable);
        verify(propertyRepository, never()).findByOwnerUserId(eq(OTHER_PARTNER_ID), any());
    }

    @Test
    void partnerWithNoAssignedPropertiesGetsEmptyList() {
        Pageable pageable = PageRequest.of(0, 20);
        when(propertyRepository.findByOwnerUserId(OTHER_PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        PageResponse<MobilePartnerPropertyResponse> response =
                service.listOwnProperties(OTHER_PARTNER_ID, pageable);

        assertEquals(0, response.totalElements());
    }

    @Test
    void bookingsAreScopedToLoggedInPartnersProperties() {
        Pageable pageable = PageRequest.of(0, 20);
        when(bookingRepository.findByPropertyOwnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(booking()), pageable, 1));

        PageResponse<MobilePartnerBookingResponse> response =
                service.listOwnBookings(PARTNER_ID, pageable);

        assertEquals(1, response.totalElements());
        assertEquals("booking-1", response.content().get(0).id());
        assertEquals("Customer One", response.content().get(0).customerName());
        assertEquals(new BigDecimal("7000"), response.content().get(0).balanceAmount());
        verify(bookingRepository).findByPropertyOwnerUserId(PARTNER_ID, pageable);
        verify(bookingRepository, never()).findByPropertyOwnerUserId(eq(OTHER_PARTNER_ID), any());
    }

    @Test
    void partnerWithNoPropertyBookingsGetsEmptyList() {
        Pageable pageable = PageRequest.of(0, 20);
        when(bookingRepository.findByPropertyOwnerUserId(OTHER_PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        PageResponse<MobilePartnerBookingResponse> response =
                service.listOwnBookings(OTHER_PARTNER_ID, pageable);

        assertEquals(0, response.totalElements());
    }

    private Property property() {
        Property property = new Property();
        property.setId("property-1");
        property.setSlug("farm-house");
        property.setTitle("Farm House");
        property.setType(PropertyType.FARMHOUSE);
        property.setCity("Gurugram");
        property.setStartingPrice(new BigDecimal("10000"));
        property.setCapacity(20);
        property.setContactPhone("9876543210");
        property.setStatus(ListingStatus.ACTIVE);
        return property;
    }

    private Booking booking() {
        Booking booking = new Booking();
        booking.setId("booking-1");
        booking.setBookingNumber("BFV-1");
        booking.setCustomerName("Customer One");
        booking.setCustomerPhone("9876543210");
        booking.setProperty(property());
        booking.setListingType(PropertyType.FARMHOUSE);
        booking.setBookingDate(LocalDate.of(2026, 12, 24));
        booking.setCheckInDate(LocalDate.of(2026, 12, 30));
        booking.setCheckOutDate(LocalDate.of(2026, 12, 31));
        booking.setAmount(new BigDecimal("10000"));
        booking.setAdvanceAmount(new BigDecimal("3000"));
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
        return booking;
    }
}
