package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.PayoutMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Where a partner's payouts go (bank account or UPI). One row per user.
 * The full account number / UPI id is only returned by the admin payout API;
 * partner-facing DTOs mask it.
 */
@Entity
@Table(name = "payout_details")
@Getter
@Setter
@NoArgsConstructor
public class PayoutDetails extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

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
}
