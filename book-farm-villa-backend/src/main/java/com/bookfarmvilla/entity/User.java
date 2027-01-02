package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.Role;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A single users table serves everyone: guests who register (default role GUEST),
 * and internal team members (STAFF / ADMIN) who manage listings and leads.
 * There is no separate "AdminUser" table — role determines what a user can do.
 */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User extends BaseEntity {

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    @JsonIgnore
    private String passwordHash;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role = Role.GUEST;

    /** Mobile number (10 digits). Also the earning identity for a listing partner. */
    private String phone;

    /**
     * Closed by admin (listing partner accounts): a closed account cannot
     * log in by password or OTP until admin activates it again. Data is
     * retained. Additive column, default false for every existing user.
     */
    @Column(name = "account_closed", nullable = false)
    private boolean accountClosed = false;

    /**
     * Listing partner signup approval: WAITING (self sign-up, cannot log
     * in yet), APPROVED (default for every existing/admin-created user),
     * REJECTED (admin rejected the sign-up). Only meaningful for role
     * LISTING_PARTNER; other roles keep APPROVED and are unaffected.
     */
    @Column(name = "listing_approval_status", nullable = false, length = 20)
    private String listingApprovalStatus = "APPROVED";

    /**
     * Aadhaar card photo from listing partner sign-up. PRIVATE: database
     * bytes only, never a public URL, never in any customer/public/app
     * response; only the ADMIN-only aadhaar-image endpoint serves it.
     */
    @Column(name = "listing_aadhaar_image", columnDefinition = "BYTEA")
    @JsonIgnore
    private byte[] listingAadhaarImage;

    @Column(name = "listing_aadhaar_content_type", length = 50)
    private String listingAadhaarContentType;

    /** Aadhaar card BACK photo. PRIVATE like the front: ADMIN-only endpoint. */
    @Column(name = "listing_aadhaar_back_image", columnDefinition = "BYTEA")
    @JsonIgnore
    private byte[] listingAadhaarBackImage;

    @Column(name = "listing_aadhaar_back_content_type", length = 50)
    private String listingAadhaarBackContentType;

    /** Profile photo from sign-up; admin waiting list + own login only. */
    @Column(name = "listing_profile_photo", columnDefinition = "BYTEA")
    @JsonIgnore
    private byte[] listingProfilePhoto;

    @Column(name = "listing_profile_photo_content_type", length = 50)
    private String listingProfilePhotoContentType;

    /**
     * Police Verification document photo from sign-up. PRIVATE like the
     * Aadhaar image: database bytes only, ADMIN-only endpoint serves it.
     */
    @Column(name = "listing_police_verification_image", columnDefinition = "BYTEA")
    @JsonIgnore
    private byte[] listingPoliceVerificationImage;

    @Column(name = "listing_police_verification_content_type", length = 50)
    private String listingPoliceVerificationContentType;

    /**
     * When true, user logged in with (or was issued) a temporary password and
     * MUST change it before using any endpoint other than profile &amp;
     * change-password (blocks payout/bank/UPI changes immediately even for old
     * tokens).
     */
    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword = false;

    /** Expiry of an issued temporary password (12h default); null once cleared. */
    @Column(name = "temp_password_expires_at")
    private java.time.Instant tempPasswordExpiresAt;

    /** When the current temporary password was issued; null once cleared. */
    @Column(name = "temp_password_issued_at")
    private java.time.Instant tempPasswordIssuedAt;

    /** Admin user id who issued the temporary password; kept for audit trail. */
    @Column(name = "temp_password_issued_by_user_id", length = 36)
    private String tempPasswordIssuedByUserId;

    /**
     * Enables the Promo Partner (Content Creator coupon 2%) section for this
     * user — allows a LISTING_PARTNER (or standalone PROMO_PARTNER) to hold
     * both sections without changing existing role-gated endpoints.
     */
    @Column(name = "promo_partner_enabled", nullable = false)
    private boolean promoPartnerEnabled = false;

    public boolean hasPromoPartnerAccess() {
        return role == Role.PROMO_PARTNER || promoPartnerEnabled;
    }
}
