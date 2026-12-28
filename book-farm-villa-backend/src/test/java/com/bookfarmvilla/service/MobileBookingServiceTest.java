package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.MobileBookingRequest;
import com.bookfarmvilla.dto.request.ReservationRequest;
import com.bookfarmvilla.dto.response.MobileBookingResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.ReservationResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MobileBookingServiceTest {

    private static final String USER_ID = "user-1";
    private static final String OTHER_USER_ID = "user-2";

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ReservationService reservationService;

    @Mock
    private PushNotificationService pushNotificationService;

    @Mock
    private PropertyAvailabilityService availabilityService;

    @Mock
    private Clock clock;

    @InjectMocks
    private MobileBookingService service;

    @Test
    void listReturnsOnlyOwnBookings() {
        Pageable pageable = PageRequest.of(0, 20);
        when(bookingRepository.findByCustomerUserId(USER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(booking("booking-1")), pageable, 1));

        PageResponse<MobileBookingResponse> response = service.listOwnBookings(USER_ID, pageable);

        assertEquals(1, response.totalElements());
        assertEquals("booking-1", response.content().get(0).id());
        assertEquals(new BigDecimal("6000"), response.content().get(0).balanceAmount());
        verify(bookingRepository).findByCustomerUserId(USER_ID, pageable);
        verify(bookingRepository, never()).findByCustomerUserId(eq(OTHER_USER_ID), any());
    }

    @Test
    void getOwnBookingSucceeds() {
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", USER_ID))
                .thenReturn(Optional.of(booking("booking-1")));

        MobileBookingResponse response = service.getOwnBooking(USER_ID, "booking-1");

        assertEquals("booking-1", response.id());
        assertEquals("Farm House", response.propertyTitle());
    }

    @Test
    void getOtherCustomersBookingIsNotFound() {
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", OTHER_USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.getOwnBooking(OTHER_USER_ID, "booking-1"));
    }

    @Test
    void createDelegatesToReservationServiceAndLinksUser() {
        User user = user(USER_ID);
        Booking created = booking("booking-9");
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(reservationService.submit(any(ReservationRequest.class))).thenReturn(new ReservationResponse(
                "booking-9", "BFV-1", new BigDecimal("4000"),
                BookingStatus.PENDING, PaymentStatus.UNPAID, "submitted"));
        when(bookingRepository.findById("booking-9")).thenReturn(Optional.of(created));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MobileBookingResponse response = service.createBooking(USER_ID, new MobileBookingRequest(
                "property-1", "UTR123456", LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31)));

        assertEquals("booking-9", response.id());
        ArgumentCaptor<ReservationRequest> reservationCaptor = ArgumentCaptor.forClass(ReservationRequest.class);
        verify(reservationService).submit(reservationCaptor.capture());
        // Identity comes from the logged-in user, never from the request body.
        assertEquals("Customer One", reservationCaptor.getValue().customerName());
        assertEquals("9876543210", reservationCaptor.getValue().customerPhone());
        ArgumentCaptor<Booking> bookingCaptor = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(bookingCaptor.capture());
        assertSame(user, bookingCaptor.getValue().getCustomerUser());
    }

    @Test
    void createOnAlreadyBookedDatesIsRejectedAndCreatesNothing() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(USER_ID)));
        org.mockito.Mockito.doThrow(new com.bookfarmvilla.exception.DuplicateResourceException(
                        "These dates are already booked for this property. Please choose different dates."))
                .when(availabilityService).assertAvailable(eq("property-1"), any(), any());

        assertThrows(com.bookfarmvilla.exception.DuplicateResourceException.class,
                () -> service.createBooking(USER_ID, new MobileBookingRequest(
                        "property-1", "UTR123456",
                        LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31))));

        verify(reservationService, never()).submit(any());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void createForUnknownUserIsUnauthorizedAndCreatesNothing() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        assertThrows(UnauthorizedException.class, () -> service.createBooking(USER_ID,
                new MobileBookingRequest("property-1", "UTR123456",
                        LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31))));

        verify(reservationService, never()).submit(any());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void confirmedBookingWithin24HoursShowsVenueContact() {
        Booking booking = venueContactBooking(BookingStatus.CONFIRMED);
        // 28 Dec 6:30 PM IST - check-in day, inside the 24-hour window.
        when(clock.instant()).thenReturn(Instant.parse("2026-12-28T13:00:00Z"));
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", USER_ID))
                .thenReturn(Optional.of(booking));

        MobileBookingResponse response = service.getOwnBooking(USER_ID, "booking-1");

        assertEquals("Venue Person", response.venueContactName());
        assertEquals("9000000001", response.venueContactPhone());
    }

    @Test
    void confirmedBookingBefore24HoursHidesVenueContact() {
        Booking booking = venueContactBooking(BookingStatus.CONFIRMED);
        // 26 Dec - more than 24 hours before 28 Dec 2:00 PM IST check-in.
        when(clock.instant()).thenReturn(Instant.parse("2026-12-26T13:00:00Z"));
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", USER_ID))
                .thenReturn(Optional.of(booking));

        MobileBookingResponse response = service.getOwnBooking(USER_ID, "booking-1");

        assertNull(response.venueContactName());
        assertNull(response.venueContactPhone());
    }

    @Test
    void pendingBookingWithin24HoursHidesVenueContact() {
        Booking booking = venueContactBooking(BookingStatus.PENDING);
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", USER_ID))
                .thenReturn(Optional.of(booking));

        MobileBookingResponse response = service.getOwnBooking(USER_ID, "booking-1");

        assertNull(response.venueContactName());
        assertNull(response.venueContactPhone());
    }

    @Test
    void completedBookingHidesVenueContact() {
        Booking booking = venueContactBooking(BookingStatus.COMPLETED);
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", USER_ID))
                .thenReturn(Optional.of(booking));

        MobileBookingResponse response = service.getOwnBooking(USER_ID, "booking-1");

        assertNull(response.venueContactName());
        assertNull(response.venueContactPhone());
    }

    private Booking venueContactBooking(BookingStatus status) {
        Booking booking = booking("booking-1");
        booking.setStatus(status);
        booking.setCheckInDate(LocalDate.of(2026, 12, 28));
        booking.setCheckOutDate(LocalDate.of(2026, 12, 29));
        booking.getProperty().setContactName("Venue Person");
        booking.getProperty().setContactPhone("9000000001");
        return booking;
    }

    private User user(String id) {
        User user = new User();
        user.setId(id);
        user.setName("Customer One");
        user.setPhone("9876543210");
        return user;
    }

    private Booking booking(String id) {
        Property property = new Property();
        property.setId("property-1");
        property.setTitle("Farm House");
        Booking booking = new Booking();
        booking.setId(id);
        booking.setBookingNumber("BFV-1");
        booking.setProperty(property);
        booking.setListingType(PropertyType.FARMHOUSE);
        booking.setBookingDate(LocalDate.of(2026, 12, 24));
        booking.setCheckInDate(LocalDate.of(2026, 12, 30));
        booking.setCheckOutDate(LocalDate.of(2026, 12, 31));
        booking.setAmount(new BigDecimal("10000"));
        booking.setAdvanceAmount(new BigDecimal("4000"));
        booking.setDiscountAmount(BigDecimal.ZERO);
        booking.setGstAmount(BigDecimal.ZERO);
        booking.setStatus(BookingStatus.PENDING);
        booking.setPaymentStatus(PaymentStatus.UNPAID);
        return booking;
    }
}
