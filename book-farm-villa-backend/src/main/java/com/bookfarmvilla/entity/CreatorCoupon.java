package com.bookfarmvilla.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Admin-created creator coupon. Default Rs 1000 discount, applied after
 * GST so it never reduces the venue-amount earning base. One use per
 * customer, own coupon blocked, optional cap on how many customers may
 * redeem. The creator earns {@code earningPercent} (default 2%) of the
 * venue amount. {@code creatorUser} is nullable: a creator onboarded by
 * name/mobile before signing up is resolved by phone at booking time.
 */
@Entity
@Table(name = "creator_coupons")
@Getter
@Setter
@NoArgsConstructor
public class CreatorCoupon extends BaseEntity {

    public static final BigDecimal DEFAULT_DISCOUNT_AMOUNT = new BigDecimal("1000");
    public static final BigDecimal DEFAULT_EARNING_PERCENT = new BigDecimal("2");

    @Column(name = "code", nullable = false, unique = true, length = 30)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "creator_user_id")
    private User creatorUser;

    @Column(name = "creator_name", nullable = false, length = 100)
    private String creatorName;

    @Column(name = "creator_phone", nullable = false, length = 20)
    private String creatorPhone;

    @Column(name = "creator_email", length = 255)
    private String creatorEmail;

    @Column(name = "instagram_id", length = 150)
    private String instagramId;

    @Column(name = "facebook_id", length = 150)
    private String facebookId;

    /** Optional minimum venue amount (excluding GST) required to apply this coupon; null = no minimum. */
    @Column(name = "min_venue_amount", precision = 12, scale = 2)
    private BigDecimal minVenueAmount;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount = DEFAULT_DISCOUNT_AMOUNT;

    /** Max customers who may redeem; null = no cap. */
    @Column(name = "user_limit")
    private Integer userLimit;

    @Column(name = "earning_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal earningPercent = DEFAULT_EARNING_PERCENT;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_by_admin_id", length = 36)
    private String createdByAdminId;

    @Column(name = "updated_by_admin_id", length = 36)
    private String updatedByAdminId;
}
