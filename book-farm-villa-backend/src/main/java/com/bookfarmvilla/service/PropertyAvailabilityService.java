package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.BookedDatesResponse;
import com.bookfarmvilla.dto.response.BookedDatesResponse.BookedRange;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyBlockedDateRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/**
 * Booked-date blocking for the property calendar (additive: reads the
 * existing bookings table, changes no website/admin flow).
 *
 * Occupancy rule: a booking blocks its nights unless it is CANCELLED.
 * PENDING blocks too - the advance has been submitted and is awaiting team
 * verification, so selling those dates again would double-book the venue.
 * Nights are [checkInDate, checkOutDate): the check-out day itself is free
 * for the next guest. Same-day bookings (check-out on or before check-in,
 * e.g. a wedding lawn event) and admin bookings recorded with only a
 * bookingDate block that single date.
 */
@Service
public class PropertyAvailabilityService {

    /** App calendar shows at most 12 months ahead; cap the public window. */
    static final long MAX_WINDOW_DAYS = 400;

    private static final List<BookingStatus> BLOCKING_STATUSES = List.of(
            BookingStatus.PENDING, BookingStatus.CONFIRMED, BookingStatus.COMPLETED);

    private final BookingRepository bookingRepository;
    private final PropertyRepository propertyRepository;
    private final PropertyBlockedDateRepository blockedDateRepository;

    public PropertyAvailabilityService(BookingRepository bookingRepository,
                                       PropertyRepository propertyRepository,
                                       PropertyBlockedDateRepository blockedDateRepository) {
        this.bookingRepository = bookingRepository;
        this.propertyRepository = propertyRepository;
        this.blockedDateRepository = blockedDateRepository;
    }

    /**
     * Public booked ranges for a property (id or slug), clipped to the
     * requested window. Defaults: today through 12 months ahead. Only dates
     * are returned - no customer data. A property that is not ACTIVE is a
     * 404, matching the public property detail behaviour.
     */
    @Transactional(readOnly = true)
    public BookedDatesResponse bookedDates(String propertyIdOrSlug, LocalDate from, LocalDate to) {
        Property property = resolveProperty(propertyIdOrSlug);
        if (property.getStatus() != ListingStatus.ACTIVE) {
            throw ResourceNotFoundException.of("Property", propertyIdOrSlug);
        }

        LocalDate windowFrom = from != null ? from : LocalDate.now();
        LocalDate windowTo = to != null ? to : windowFrom.plusMonths(12);
        if (windowTo.isBefore(windowFrom)) {
            throw new BadRequestException("End date cannot be before start date.");
        }
        if (ChronoUnit.DAYS.between(windowFrom, windowTo) > MAX_WINDOW_DAYS) {
            throw new BadRequestException("Date range is too large. Please request at most "
                    + MAX_WINDOW_DAYS + " days at a time.");
        }

        List<BookedRange> ranges = blockingRanges(property.getId(), windowFrom, windowTo);
        TreeSet<LocalDate> nights = new TreeSet<>();
        for (BookedRange range : ranges) {
            LocalDate night = range.checkInDate().isBefore(windowFrom) ? windowFrom : range.checkInDate();
            LocalDate lastNight = range.checkOutDate().minusDays(1);
            if (lastNight.isAfter(windowTo)) {
                lastNight = windowTo;
            }
            while (!night.isAfter(lastNight)) {
                nights.add(night);
                night = night.plusDays(1);
            }
        }
        // Partner-blocked dates are unavailable too: merge them into the
        // flattened nights so app + website calendars block them as-is.
        List<LocalDate> blocked = blockedDates(property.getId(), windowFrom, windowTo);
        nights.addAll(blocked);
        return new BookedDatesResponse(property.getId(), ranges, List.copyOf(nights), blocked);
    }

    /**
     * Double-booking guard for the mobile booking path. Must be called
     * inside the caller's transaction: it takes a pessimistic write lock on
     * the property row first, so two app bookings for the same property are
     * serialized and the second one re-reads the first one's committed
     * booking before deciding. Back-to-back stays (one guest's check-out day
     * is the next guest's check-in day) are allowed.
     *
     * A missing/inactive property is left for the existing reservation flow
     * to reject with its usual error, so this guard changes nothing there.
     */
    @Transactional
    public void assertAvailable(String propertyId, LocalDate checkInDate, LocalDate checkOutDate) {
        if (checkInDate == null || checkOutDate == null || !checkOutDate.isAfter(checkInDate)) {
            return; // Date-shape errors keep their existing handling downstream.
        }
        Property property = propertyRepository.findByIdForUpdate(propertyId).orElse(null);
        if (property == null || property.getStatus() != ListingStatus.ACTIVE) {
            return;
        }
        for (BookedRange range : blockingRanges(propertyId, checkInDate, checkOutDate.minusDays(1))) {
            if (range.checkInDate().isBefore(checkOutDate) && checkInDate.isBefore(range.checkOutDate())) {
                throw new DuplicateResourceException(
                        "These dates are already booked for this property. Please choose different dates.");
            }
        }
        // Partner-blocked nights in [checkIn, checkOut) reject the booking
        // the same way, on the app and the website alike.
        if (!blockedDates(propertyId, checkInDate, checkOutDate.minusDays(1)).isEmpty()) {
            throw new DuplicateResourceException(
                    "These dates are not available for this property. Please choose different dates.");
        }
    }

    /** Partner-blocked nights of one property inside the inclusive window. */
    private List<LocalDate> blockedDates(String propertyId, LocalDate from, LocalDate to) {
        return blockedDateRepository
                .findByProperty_IdAndBlockedDateBetweenOrderByBlockedDateAsc(propertyId, from, to)
                .stream()
                .map(com.bookfarmvilla.entity.PropertyBlockedDate::getBlockedDate)
                .toList();
    }

    /** Normalized blocking ranges overlapping the inclusive window [from, to]. */
    private List<BookedRange> blockingRanges(String propertyId, LocalDate from, LocalDate to) {
        return bookingRepository.findBlockingBookings(propertyId, BLOCKING_STATUSES, from, to).stream()
                .map(PropertyAvailabilityService::toRange)
                .filter(range -> range != null
                        && !range.checkInDate().isAfter(to)
                        && range.checkOutDate().isAfter(from))
                .sorted(Comparator.comparing(BookedRange::checkInDate)
                        .thenComparing(BookedRange::checkOutDate))
                .toList();
    }

    private static BookedRange toRange(Booking booking) {
        LocalDate start = booking.getCheckInDate() != null ? booking.getCheckInDate() : booking.getBookingDate();
        if (start == null) {
            return null;
        }
        LocalDate end = booking.getCheckOutDate();
        if (end == null || !end.isAfter(start)) {
            end = start.plusDays(1);
        }
        return new BookedRange(start, end);
    }

    private Property resolveProperty(String propertyIdOrSlug) {
        return propertyRepository.findById(propertyIdOrSlug)
                .or(() -> propertyRepository.findBySlug(propertyIdOrSlug))
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyIdOrSlug));
    }
}
