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
}
