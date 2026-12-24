package com.bookfarmvilla.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * "This user joined through that referrer's code." One row per referred
 * user (unique), so a person can only ever be referred once, and never
 * by themselves (enforced in service and DB check).
 */
@Entity
@Table(name = "referral_joins")
@Getter
@Setter
@NoArgsConstructor
public class ReferralJoin extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "referrer_user_id", nullable = false)
    private User referrerUser;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "referred_user_id", nullable = false, unique = true)
    private User referredUser;
}
