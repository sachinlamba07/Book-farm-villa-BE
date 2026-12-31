package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.util.EarningUnlock;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One Refer &amp; Earn earning for one booking and source (referral /
 * creator coupon / listing). Base is the venue amount, excluding GST and
 * coupon/discount, same as the Slice 3 partner money split. Pending
 * until the partner taps Check-out (opens immediately) or 36 hours
 * after the booking date (Nitin rule, 29 Dec); see EarningUnlock.
 * Cancelled, refunded and unpaid bookings count towards no balance.
 * Availability is computed at read time.
 */
@Entity
@Table(name = "referral_earnings")
@Getter
@Setter
@NoArgsConstructor
public class ReferralEarning extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "earner_user_id", nullable = false)
    private User earnerUser;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 20)
    private ReferralEarningSource sourceType;

    /** The referred friend for REFERRAL earnings; null otherwise. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_user_id")
    private User sourceUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coupon_id")
    private CreatorCoupon coupon;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id")
    private Property property;

    @Column(name = "venue_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal venueAmount;

    @Column(name = "percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal percent;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "available_at", nullable = false)
    private Instant availableAt;

    @Column(name = "unlock_notified", nullable = false)
    private boolean unlockNotified = false;

    /** Pending until check-out / booking date + 36h; cancelled never opens. */
    public boolean isAvailableAt(Instant now) {
        return EarningUnlock.isOpen(availableAt, booking, now);
    }

    /** Cancelled, refunded or unpaid booking ki earning kisi balance
     *  me nahi gini jayegi (1% sirf paid / partially paid par). */
    public boolean isCancelled() {
        return booking != null && (booking.getStatus() == BookingStatus.CANCELLED
                || booking.getPaymentStatus() == PaymentStatus.REFUNDED
                || booking.getPaymentStatus() == PaymentStatus.UNPAID);
    }
}
