package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.PasswordResetRequestStatus;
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

import java.time.Instant;

/**
 * Forgot-password request from a Listing Partner. Verified manually by Admin
 * against the partner's private Aadhaar documents (no paid OTP/SMS/link).
 */
@Entity
@Table(name = "listing_partner_password_reset_requests")
@Getter
@Setter
@NoArgsConstructor
public class ListingPartnerPasswordResetRequest extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false, length = 30)
    private String mobile;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PasswordResetRequestStatus status = PasswordResetRequestStatus.PENDING;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "processed_by_user_id")
    private User processedByUser;

    @Column(name = "temp_password_expires_at")
    private Instant tempPasswordExpiresAt;
}
