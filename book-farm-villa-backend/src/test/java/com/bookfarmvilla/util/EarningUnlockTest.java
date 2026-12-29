package com.bookfarmvilla.util;

import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EarningUnlockTest {

    // Old row stored under the previous rule: check-out 28 Dec 11:00 AM
    // IST + 12 hours = 28 Dec 11:00 PM IST.
    private static final Instant OLD_STORED = Instant.parse("2026-12-28T17:30:00Z");

    private Booking booking(LocalDate checkIn, LocalDate checkOut) {
        Booking booking = new Booking();
        booking.setBookingDate(checkIn);
        booking.setCheckInDate(checkIn);
        booking.setCheckOutDate(checkOut);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
        return booking;
    }

    @Test
    void bookingWithNoTapOpens36HoursAfterBookingDate() {
        // Nitin rule (29 Dec): booking date 27 Dec, scheduled check-in
        // 2:00 PM IST + 36 hours = 29 Dec 2:00 AM IST, tap or no tap.
        Booking booking = booking(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 28));

        assertEquals(Instant.parse("2026-12-28T20:30:00Z"),
                EarningUnlock.effective(OLD_STORED, booking,
                        Instant.parse("2026-12-28T08:57:00Z")));
        assertFalse(EarningUnlock.isOpen(OLD_STORED, booking,
                Instant.parse("2026-12-28T20:29:00Z")));
        assertTrue(EarningUnlock.isOpen(OLD_STORED, booking,
                Instant.parse("2026-12-28T20:30:00Z")));
    }

    @Test
    void multiDayStayNeverOpensBeforeCheckOut() {
        Booking booking = booking(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 30));
        Instant stored = Instant.parse("2026-12-30T17:30:00Z");

        assertFalse(EarningUnlock.isOpen(stored, booking,
                Instant.parse("2026-12-28T08:30:00Z")));
        // Check-out 30 Dec 11:00 AM IST.
        assertTrue(EarningUnlock.isOpen(stored, booking,
                Instant.parse("2026-12-30T05:30:00Z")));
    }

    @Test
    void checkInTapDoesNotChange36HoursAndCheckOutTapOpensImmediately() {
        Booking booking = booking(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 28));
        booking.setPartnerCheckinAt(Instant.parse("2026-12-27T10:00:00Z"));

        // Still booking date 27 Dec 2:00 PM IST + 36 hours.
        assertFalse(EarningUnlock.isOpen(OLD_STORED, booking,
                Instant.parse("2026-12-28T20:29:00Z")));
        assertTrue(EarningUnlock.isOpen(OLD_STORED, booking,
                Instant.parse("2026-12-28T20:30:00Z")));

        booking.setPartnerCheckoutAt(Instant.parse("2026-12-28T05:30:00Z"));
        booking.setStatus(BookingStatus.COMPLETED);
        assertTrue(EarningUnlock.isOpen(OLD_STORED, booking,
                Instant.parse("2026-12-28T05:30:00Z")));
    }

    @Test
    void completedOpensNowAndCancelledNeverOpens() {
        Booking completed = booking(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 28));
        completed.setStatus(BookingStatus.COMPLETED);
        assertTrue(EarningUnlock.isOpen(OLD_STORED, completed,
                Instant.parse("2026-12-27T12:00:00Z")));

        Booking cancelled = booking(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 28));
        cancelled.setStatus(BookingStatus.CANCELLED);
        assertFalse(EarningUnlock.isOpen(OLD_STORED, cancelled,
                Instant.parse("2027-01-01T00:00:00Z")));
    }
}
