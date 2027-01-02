package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.PayoutMethod;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.entity.enums.PayoutStatus;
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
 * A partner's request to withdraw from their available balance.
 *
 * Account details are a snapshot copied from PayoutDetails when the request
 * is created, so editing payout details later never reroutes an existing
 * request. Only REQUESTED and PAID requests deduct from the available
 * balance; marking one FAILED (remark compulsory) returns its amount.
 */
@Entity
@Table(name = "payout_requests")
@Getter
@Setter
@NoArgsConstructor
public class PayoutRequest extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PayoutMethod method;

    @Column(name = "account_holder_name")
    private String accountHolderName;

    @Column(name = "account_number", length = 34)
    private String accountNumber;

    @Column(length = 11)
    private String ifsc;

    @Column(name = "upi_id")
    private String upiId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PayoutStatus status = PayoutStatus.REQUESTED;

    /** Earning bucket this payout withdraws from (LISTING / PROMO); NULL for legacy rows. */
    @Enumerated(EnumType.STRING)
    @Column(name = "source", length = 20)
    private PayoutSource source;

    @Column(length = 1000)
    private String remark;

    /** Admin who marked the payout PAID/FAILED. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "processed_by_user_id")
    private User processedByUser;

    @Column(name = "processed_at")
    private Instant processedAt;
}
