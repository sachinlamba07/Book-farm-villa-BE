package com.bookfarmvilla.util;

import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.enums.BookingStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * When booking earnings open (partner locked 10%, Refer &amp; Earn,
 * creator coupon and Listing Partner 1% - one rule everywhere).
 *
 * Nitin rule (28 Dec): a Check-out tap opens the money immediately; if
 * Check-out is never tapped, the money opens 24 hours after the
 * Check-in tap. Rows created before that rule stored a modelled
 * "check-out + 12 hours" time, which kept money showing as Locked in
 * the summary long after Money History already called it Available
 * (and it could not be withdrawn either). Availability is therefore
 * computed at read time from the booking itself:
 *
 * - COMPLETED booking: open now (Check-out tap time if there is one).
 * - Check-in tapped: open at check-in + 24 hours at the latest.
 * - No tap at all (old bookings from before the buttons existed):
 *   open at the later of scheduled check-in + 24 hours and the
 *   scheduled check-out time, so a multi-day stay never opens early.
 *
 * The stored time is only ever moved earlier by this, never later.
 */
public final class EarningUnlock {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalTime DEFAULT_CHECK_IN_TIME = LocalTime.of(14, 0);
    private static final LocalTime DEFAULT_CHECK_OUT_TIME = LocalTime.of(11, 0);

    private EarningUnlock() {
    }

    /** Modelled unlock time for a newly created earning row. */
    public static Instant modelled(Booking booking) {
        Instant fallback = fallback(booking);
        return fallback != null ? fallback : Instant.now();
    }

    /** Effective unlock time of an existing row, read at {@code now}. */
    public static Instant effective(Instant stored, Booking booking, Instant now) {
        if (booking == null) {
            return stored;
        }
        if (booking.getStatus() == BookingStatus.COMPLETED) {
            Instant opened = booking.getPartnerCheckoutAt() != null
                    ? booking.getPartnerCheckoutAt()
                    : now;
            return stored != null && stored.isBefore(opened) ? stored : opened;
        }
        Instant candidate = booking.getPartnerCheckinAt() != null
                ? booking.getPartnerCheckinAt().plus(24, ChronoUnit.HOURS)
                : fallback(booking);
        if (candidate == null) {
            return stored;
        }
        return stored != null && stored.isBefore(candidate) ? stored : candidate;
    }

    public static boolean isOpen(Instant stored, Booking booking, Instant now) {
        if (booking != null && booking.getStatus() == BookingStatus.CANCELLED) {
            return false;
        }
        Instant opensAt = effective(stored, booking, now);
        return opensAt != null && !now.isBefore(opensAt);
    }

    /**
     * No-tap fallback: later of scheduled check-in + 24 hours and the
     * scheduled check-out time. Null when the booking has no dates.
     */
    private static Instant fallback(Booking booking) {
        if (booking == null) {
            return null;
        }
        LocalDate checkInDate = booking.getCheckInDate() != null
                ? booking.getCheckInDate()
                : booking.getBookingDate();
        if (checkInDate == null) {
            return null;
        }
        LocalTime checkInTime = booking.getStartTime() != null
                ? booking.getStartTime()
                : DEFAULT_CHECK_IN_TIME;
        Instant checkInPlus24 = checkInDate.atTime(checkInTime).atZone(IST)
                .plusHours(24).toInstant();
        LocalDate checkOutDate = booking.getCheckOutDate() != null
                ? booking.getCheckOutDate()
                : checkInDate;
        LocalTime checkOutTime = booking.getEndTime() != null
                ? booking.getEndTime()
                : DEFAULT_CHECK_OUT_TIME;
        Instant checkOut = checkOutDate.atTime(checkOutTime).atZone(IST).toInstant();
        return checkInPlus24.isAfter(checkOut) ? checkInPlus24 : checkOut;
    }
}
