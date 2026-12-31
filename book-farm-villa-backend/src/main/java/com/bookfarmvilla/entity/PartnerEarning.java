package com.bookfarmvilla.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Money split for one booking, created when the advance payment is confirmed
 * (see PartnerMoneyService.createForBooking). Exactly one row per booking.
 *
 * Base is the venue amount, excluding GST and coupon/discount. Split of the
 * venue amount: 20% partner withdrawal share (opens 7 days before the
 * booking/check-in date at 2:00 PM IST), 10% company commission, 10% locked
 * until the Check-out tap (opens immediately) or booking date + 36 hours.
 * Whether a part is currently available is computed at read time (see
 * EarningUnlock), not stored, so it can never go stale.
 */
@Entity
@Table(name = "partner_earnings")
@Getter
@Setter
@NoArgsConstructor
public class PartnerEarning extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false, unique = true)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "partner_user_id", nullable = false)
    private User partnerUser;

    @Column(name = "venue_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal venueAmount;

    @Column(name = "withdrawal_share_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal withdrawalShareAmount;

    @Column(name = "commission_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal commissionAmount;

    @Column(name = "locked_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal lockedAmount;

    @Column(name = "withdrawal_opens_at", nullable = false)
    private Instant withdrawalOpensAt;

    @Column(name = "locked_opens_at", nullable = false)
    private Instant lockedOpensAt;

    @Column(name = "unlock_notified", nullable = false)
    private boolean unlockNotified = false;
}
