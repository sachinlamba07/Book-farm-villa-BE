package com.bookfarmvilla.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Mobile Refer &amp; Earn profile: one generated referral code per user.
 * Default limit is 5 referred people at 2% of the venue amount on the
 * friend's first booking. Creators are unlimited with an admin-set
 * percent. Created lazily the first time the user opens Refer &amp; Earn
 * (or when admin sets their limit/percent). This is separate from the
 * website lead-referral {@code referrals} table.
 */
@Entity
@Table(name = "referral_profiles")
@Getter
@Setter
@NoArgsConstructor
public class ReferralProfile extends BaseEntity {

    public static final int DEFAULT_REFERRAL_LIMIT = 5;
    public static final BigDecimal DEFAULT_EARNING_PERCENT = new BigDecimal("2");

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "code", nullable = false, unique = true, length = 20)
    private String code;

    @Column(name = "referral_limit", nullable = false)
    private int referralLimit = DEFAULT_REFERRAL_LIMIT;

    @Column(name = "unlimited", nullable = false)
    private boolean unlimited;

    @Column(name = "creator", nullable = false)
    private boolean creator;

    @Column(name = "earning_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal earningPercent = DEFAULT_EARNING_PERCENT;
}
