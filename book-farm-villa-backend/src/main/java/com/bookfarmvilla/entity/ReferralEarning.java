package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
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
 * until checkout/completion: {@code availableAt} is modelled from the
 * check-out date at end time (default 11:00 AM IST) + 12 hours because
 * Booking has no checkout timestamp yet; a booking marked COMPLETED
 * releases the earning immediately. Cancelled bookings count towards
 * no balance. Availability is computed at read time, never stored.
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

    /** Pending until checkout/completion; cancelled never becomes available. */
    public boolean isAvailableAt(Instant now) {
        if (booking != null && booking.getStatus() == BookingStatus.CANCELLED) {
            return false;
        }
        if (booking != null && booking.getStatus() == BookingStatus.COMPLETED) {
            return true;
        }
        return !now.isBefore(availableAt);
    }

    public boolean isCancelled() {
        return booking != null && booking.getStatus() == BookingStatus.CANCELLED;
    }
}
