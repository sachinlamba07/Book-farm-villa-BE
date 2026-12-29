package com.bookfarmvilla.util;

import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * When booking earnings open (partner locked 10%, Refer &amp; Earn,
 * creator coupon and Listing Partner 1% - one rule everywhere).
 *
 * Nitin rule (29 Dec): a Check-out tap opens the money immediately;
 * if Check-out is never tapped, the money opens automatically 36
 * hours after the booking (scheduled check-in) date and time - the
 * Check-in tap does not matter, so it also works while the official
 * app is not live yet. Availability is computed at read time from
 * the booking itself, so rows stored under the old 24-hour rule
 * follow the same 36-hour time:
 *
 * - COMPLETED booking: open now (Check-out tap time if there is one).
 * - Otherwise: open at the later of scheduled check-in + 36 hours
 *   and the scheduled check-out time, so a multi-day stay never
 *   opens before check-out. A normal one-day stay (2:00 PM check-in)
 *   opens exactly 36 hours after check-in.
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
        Instant candidate = fallback(booking);
        return candidate != null ? candidate : stored;
    }

    public static boolean isOpen(Instant stored, Booking booking, Instant now) {
        if (booking != null && (booking.getStatus() == BookingStatus.CANCELLED
                || booking.getPaymentStatus() == PaymentStatus.REFUNDED
                || booking.getPaymentStatus() == PaymentStatus.UNPAID)) {
            return false;
        }
        Instant opensAt = effective(stored, booking, now);
        return opensAt != null && !now.isBefore(opensAt);
    }

    /**
     * Auto-unlock time: later of scheduled check-in (booking date)
     * + 36 hours and the scheduled check-out time. Null when the
     * booking has no dates.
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
        Instant checkInPlus36 = checkInDate.atTime(checkInTime).atZone(IST)
                .plusHours(36).toInstant();
        LocalDate checkOutDate = booking.getCheckOutDate() != null
                ? booking.getCheckOutDate()
                : checkInDate;
        LocalTime checkOutTime = booking.getEndTime() != null
                ? booking.getEndTime()
                : DEFAULT_CHECK_OUT_TIME;
        Instant checkOut = checkOutDate.atTime(checkOutTime).atZone(IST).toInstant();
        return checkInPlus36.isAfter(checkOut) ? checkInPlus36 : checkOut;
    }
}
