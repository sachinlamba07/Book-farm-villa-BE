package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.MobileBookingRequest;
import com.bookfarmvilla.dto.request.ReservationRequest;
import com.bookfarmvilla.dto.response.MobileBookingResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.ReservationResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * Customer-scoped bookings for the mobile app.
 *
 * Ownership rule: a customer only ever sees bookings whose customer_user_id
 * is their own user id (from the JWT). Another customer's booking id returns
 * 404, so booking existence is not leaked. There is deliberately no cancel
 * endpoint here - cancellation goes through a support ticket (later slice),
 * matching the app rule that customers cannot cancel directly.
 *
 * Creation delegates to the existing ReservationService (same pricing,
 * advance calculation and BookingService persistence as the website), then
 * links the created booking to the logged-in user. No pricing logic is
 * duplicated.
 */
@Service
public class MobileBookingService {

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final ReservationService reservationService;
    private final PushNotificationService pushNotificationService;
    private InAppNotificationService inAppNotificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }
    private final PropertyAvailabilityService availabilityService;
    private final Clock clock;

    public MobileBookingService(BookingRepository bookingRepository,
                                UserRepository userRepository,
                                ReservationService reservationService,
                                PushNotificationService pushNotificationService,
                                PropertyAvailabilityService availabilityService,
                                Clock clock) {
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.reservationService = reservationService;
        this.pushNotificationService = pushNotificationService;
        this.availabilityService = availabilityService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<MobileBookingResponse> listOwnBookings(String userId, Pageable pageable) {
        Page<Booking> page = bookingRepository.findByCustomerUserId(userId, unsorted(pageable));
        return PageResponse.from(page.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public MobileBookingResponse getOwnBooking(String userId, String bookingId) {
        Booking booking = bookingRepository.findByIdAndCustomerUserId(bookingId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Booking", bookingId));
        return toResponse(booking);
    }

    @Transactional
    public MobileBookingResponse createBooking(String userId, MobileBookingRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        if (user.getPhone() == null || user.getPhone().isBlank()) {
            throw new UnauthorizedException("A mobile number is required to book from the app");
        }

        // Double-booking guard (mobile path only): rejects dates already
        // occupied by a non-cancelled booking, under a property-row lock so
        // two app customers cannot take the same dates at the same time.
        availabilityService.assertAvailable(request.propertyId(), request.checkInDate(), request.checkOutDate());

        ReservationResponse reservation = reservationService.submit(new ReservationRequest(
                request.propertyId(),
                user.getName(),
                user.getPhone(),
                request.transactionReference(),
                request.checkInDate(),
                request.checkOutDate(),
                request.guests()));

        Booking booking = bookingRepository.findById(reservation.bookingId())
                .orElseThrow(() -> ResourceNotFoundException.of("Booking", reservation.bookingId()));
        booking.setCustomerUser(user);
        Booking saved = bookingRepository.save(booking);
        // Push to the property owner: a new booking request has come in
        // (advance verification/confirmation still happens in admin).
        if (saved.getProperty() != null && saved.getProperty().getOwnerUser() != null) {
            pushNotificationService.notifyUser(saved.getProperty().getOwnerUser().getId(),
                    "New booking received",
                    "A new booking request has come in for "
                            + saved.getProperty().getTitle() + ".",
                    java.util.Map.of("type", "NEW_BOOKING", "bookingId", saved.getId()));
            if (inAppNotificationService != null) {
                inAppNotificationService.notifySafely(
                        saved.getProperty().getOwnerUser().getId(),
                        "NEW_BOOKING",
                        "New booking request",
                        "A new booking request has come in for " + saved.getProperty().getTitle() + ".",
                        "BOOKING",
                        saved.getId());
            }
        }
        return toResponse(saved);
    }

    private MobileBookingResponse toResponse(Booking booking) {
        BigDecimal amount = booking.getAmount() != null ? booking.getAmount() : BigDecimal.ZERO;
        BigDecimal advance = booking.getAdvanceAmount() != null ? booking.getAdvanceAmount() : BigDecimal.ZERO;
        BigDecimal balance = amount.subtract(advance);
        if (balance.signum() < 0) {
            balance = BigDecimal.ZERO;
        }
        boolean showVenueContact = venueContactVisible(booking);
        return new MobileBookingResponse(
                booking.getId(),
                booking.getBookingNumber(),
                booking.getProperty() != null ? booking.getProperty().getId() : null,
                booking.getProperty() != null ? booking.getProperty().getTitle() : null,
                booking.getListingType(),
                booking.getBookingDate(),
                booking.getCheckInDate(),
                booking.getCheckOutDate(),
                booking.getStartTime(),
                booking.getEndTime(),
                amount,
                advance,
                balance,
                booking.getDiscountAmount(),
                venueAmount(booking),
                gstRate(booking),
                booking.getGstAmount(),
                booking.getPaymentMode(),
                booking.getStatus(),
                booking.getPaymentStatus(),
                booking.getPartnerAcceptedAt(),
                booking.getPartnerCheckinAt(),
                booking.getPartnerCheckoutAt(),
                showVenueContact ? blankToNull(booking.getProperty().getContactName()) : null,
                showVenueContact ? blankToNull(booking.getProperty().getContactPhone()) : null,
                booking.getCreatedAt(),
                booking.getModifiedAt());
    }

    /**
     * Venue contact reveal rule: only the booking's own customer (this
     * service is already customer-scoped), only a CONFIRMED booking, and
     * only from 24 hours before check-in (2:00 PM IST on the check-in
     * date, same-day bookings included) until check-out (11:00 AM IST
     * on the check-out date). Pending/cancelled/completed bookings and
     * earlier views get null, so the number cannot leak early and
     * bypass the platform.
     */
    private boolean venueContactVisible(Booking booking) {
        Property property = booking.getProperty();
        if (property == null || booking.getStatus() != BookingStatus.CONFIRMED) {
            return false;
        }
        LocalDate checkIn = booking.getCheckInDate() != null
                ? booking.getCheckInDate() : booking.getBookingDate();
        if (checkIn == null) {
            return false;
        }
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        Instant opensAt = checkIn.atTime(LocalTime.of(14, 0)).atZone(ist).toInstant()
                .minusSeconds(24 * 60 * 60);
        LocalDate checkOut = booking.getCheckOutDate() != null
                ? booking.getCheckOutDate() : checkIn.plusDays(1);
        Instant closesAt = checkOut.atTime(LocalTime.of(11, 0)).atZone(ist).toInstant();
        Instant now = clock.instant();
        return !now.isBefore(opensAt) && now.isBefore(closesAt);
    }

    /** Venue amount excluding GST/coupon: amount + discount - GST. */
    private BigDecimal venueAmount(Booking booking) {
        BigDecimal amount = booking.getAmount() != null ? booking.getAmount() : BigDecimal.ZERO;
        BigDecimal discount = booking.getDiscountAmount() != null
                ? booking.getDiscountAmount() : BigDecimal.ZERO;
        BigDecimal gst = booking.getGstAmount() != null ? booking.getGstAmount() : BigDecimal.ZERO;
        return amount.add(discount).subtract(gst);
    }

    private int gstRate(Booking booking) {
        BigDecimal venue = venueAmount(booking);
        BigDecimal gst = booking.getGstAmount() != null ? booking.getGstAmount() : BigDecimal.ZERO;
        if (venue.signum() <= 0 || gst.signum() <= 0) {
            return 0;
        }
        return gst.multiply(new BigDecimal("100"))
                .divide(venue, 0, java.math.RoundingMode.HALF_UP).intValue();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Ordering is fixed in the repository query; client sort is ignored. */
    private Pageable unsorted(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }
}
