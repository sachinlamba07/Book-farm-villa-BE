package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.BookedDatesResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.entity.PropertyBlockedDate;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyBlockedDateRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PropertyAvailabilityServiceTest {

    private static final String PROPERTY_ID = "property-1";
    private static final LocalDate FROM = LocalDate.of(2027, 1, 1);
    private static final LocalDate TO = LocalDate.of(2027, 1, 31);

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private PropertyBlockedDateRepository blockedDateRepository;

    @InjectMocks
    private PropertyAvailabilityService service;

    @BeforeEach
    void noBlockedDatesByDefault() {
        lenient().when(blockedDateRepository
                        .findByProperty_IdAndBlockedDateBetweenOrderByBlockedDateAsc(any(), any(), any()))
                .thenReturn(List.of());
    }

    @Test
    void bookedDatesReturnsNightsExcludingCheckOutDay() {
        when(propertyRepository.findById(PROPERTY_ID)).thenReturn(Optional.of(property(ListingStatus.ACTIVE)));
        when(bookingRepository.findBlockingBookings(eq(PROPERTY_ID), any(), eq(FROM), eq(TO)))
                .thenReturn(List.of(
                        booking(BookingStatus.CONFIRMED, LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12)),
                        // Same-day lawn event: check-out = check-in blocks that one date.
                        booking(BookingStatus.PENDING, LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 20)),
                        // Admin booking with only a bookingDate blocks that date.
                        booking(BookingStatus.CONFIRMED, null, null)));

        BookedDatesResponse response = service.bookedDates(PROPERTY_ID, FROM, TO);

        assertEquals(PROPERTY_ID, response.propertyId());
        assertEquals(3, response.bookedRanges().size());
        // Nights: Jan 10, 11 (not 12 - check-out day), Jan 20, Jan 25 (bookingDate).
        assertEquals(List.of(
                LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 11),
                LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 25)), response.bookedDates());
    }

    @Test
    void bookedDatesClipsNightsToWindowButKeepsFullRange() {
        when(propertyRepository.findById(PROPERTY_ID)).thenReturn(Optional.of(property(ListingStatus.ACTIVE)));
        when(bookingRepository.findBlockingBookings(eq(PROPERTY_ID), any(), eq(FROM), eq(TO)))
                .thenReturn(List.of(
                        booking(BookingStatus.CONFIRMED, LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 3))));

        BookedDatesResponse response = service.bookedDates(PROPERTY_ID, FROM, TO);

        assertEquals(LocalDate.of(2026, 12, 30), response.bookedRanges().get(0).checkInDate());
        assertEquals(List.of(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 2)), response.bookedDates());
    }

    @Test
    void bookedDatesForInactiveOrUnknownPropertyIsNotFound() {
        when(propertyRepository.findById(PROPERTY_ID)).thenReturn(Optional.of(property(ListingStatus.INACTIVE)));
        assertThrows(ResourceNotFoundException.class, () -> service.bookedDates(PROPERTY_ID, FROM, TO));

        when(propertyRepository.findById("missing")).thenReturn(Optional.empty());
        when(propertyRepository.findBySlug("missing")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.bookedDates("missing", FROM, TO));
    }

    @Test
    void bookedDatesRejectsInvertedOrOversizedWindow() {
        when(propertyRepository.findById(PROPERTY_ID)).thenReturn(Optional.of(property(ListingStatus.ACTIVE)));
        assertThrows(BadRequestException.class, () -> service.bookedDates(PROPERTY_ID, TO, FROM));
        assertThrows(BadRequestException.class,
                () -> service.bookedDates(PROPERTY_ID, FROM, FROM.plusDays(401)));
    }

    @Test
    void assertAvailableRejectsOverlappingDates() {
        when(propertyRepository.findByIdForUpdate(PROPERTY_ID))
                .thenReturn(Optional.of(property(ListingStatus.ACTIVE)));
        when(bookingRepository.findBlockingBookings(eq(PROPERTY_ID), any(), any(), any()))
                .thenReturn(List.of(
                        booking(BookingStatus.PENDING, LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12))));

        assertThrows(DuplicateResourceException.class, () -> service.assertAvailable(
                PROPERTY_ID, LocalDate.of(2027, 1, 11), LocalDate.of(2027, 1, 13)));
        assertThrows(DuplicateResourceException.class, () -> service.assertAvailable(
                PROPERTY_ID, LocalDate.of(2027, 1, 9), LocalDate.of(2027, 1, 11)));
    }

    @Test
    void assertAvailableAllowsBackToBackStays() {
        when(propertyRepository.findByIdForUpdate(PROPERTY_ID))
                .thenReturn(Optional.of(property(ListingStatus.ACTIVE)));
        when(bookingRepository.findBlockingBookings(eq(PROPERTY_ID), any(), any(), any()))
                .thenReturn(List.of(
                        booking(BookingStatus.CONFIRMED, LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12))));

        // Check-in on the previous guest's check-out day, and check-out on
        // the next guest's check-in day, are both fine (no exception).
        service.assertAvailable(PROPERTY_ID, LocalDate.of(2027, 1, 12), LocalDate.of(2027, 1, 14));
        service.assertAvailable(PROPERTY_ID, LocalDate.of(2027, 1, 8), LocalDate.of(2027, 1, 10));
    }

    @Test
    void assertAvailableLeavesMissingOrInactivePropertyToReservationFlow() {
        when(propertyRepository.findByIdForUpdate("missing")).thenReturn(Optional.empty());
        service.assertAvailable("missing", LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12));

        when(propertyRepository.findByIdForUpdate(PROPERTY_ID))
                .thenReturn(Optional.of(property(ListingStatus.INACTIVE)));
        service.assertAvailable(PROPERTY_ID, LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12));
    }

    @Test
    void bookedDatesMergesPartnerBlockedDates() {
        when(propertyRepository.findById(PROPERTY_ID)).thenReturn(Optional.of(property(ListingStatus.ACTIVE)));
        when(bookingRepository.findBlockingBookings(eq(PROPERTY_ID), any(), eq(FROM), eq(TO)))
                .thenReturn(List.of());
        PropertyBlockedDate blocked = new PropertyBlockedDate();
        blocked.setBlockedDate(LocalDate.of(2027, 1, 15));
        when(blockedDateRepository
                .findByProperty_IdAndBlockedDateBetweenOrderByBlockedDateAsc(PROPERTY_ID, FROM, TO))
                .thenReturn(List.of(blocked));

        BookedDatesResponse response = service.bookedDates(PROPERTY_ID, FROM, TO);

        // Blocked night shows as unavailable everywhere, and separately.
        assertEquals(List.of(LocalDate.of(2027, 1, 15)), response.bookedDates());
        assertEquals(List.of(LocalDate.of(2027, 1, 15)), response.blockedDates());
    }

    @Test
    void assertAvailableRejectsPartnerBlockedDates() {
        when(propertyRepository.findByIdForUpdate(PROPERTY_ID))
                .thenReturn(Optional.of(property(ListingStatus.ACTIVE)));
        when(bookingRepository.findBlockingBookings(eq(PROPERTY_ID), any(), any(), any()))
                .thenReturn(List.of());
        PropertyBlockedDate blocked = new PropertyBlockedDate();
        blocked.setBlockedDate(LocalDate.of(2027, 1, 15));
        when(blockedDateRepository
                .findByProperty_IdAndBlockedDateBetweenOrderByBlockedDateAsc(any(), any(), any()))
                .thenReturn(List.of(blocked));

        assertThrows(DuplicateResourceException.class, () -> service.assertAvailable(
                PROPERTY_ID, LocalDate.of(2027, 1, 14), LocalDate.of(2027, 1, 16)));
    }

    private Property property(ListingStatus status) {
        Property property = new Property();
        property.setId(PROPERTY_ID);
        property.setStatus(status);
        return property;
    }

    private Booking booking(BookingStatus status, LocalDate checkIn, LocalDate checkOut) {
        Booking booking = new Booking();
        booking.setStatus(status);
        booking.setBookingDate(LocalDate.of(2027, 1, 25));
        booking.setCheckInDate(checkIn);
        booking.setCheckOutDate(checkOut);
        return booking;
    }
}
