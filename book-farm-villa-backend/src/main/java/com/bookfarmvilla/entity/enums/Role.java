package com.bookfarmvilla.entity.enums;

/**
 * Role of a user in the system.
 * GUEST is the default role for anyone who self-registers (or is created implicitly).
 * STAFF and ADMIN are internal team roles used to manage listings and leads.
 */
public enum Role {
    GUEST,
    STAFF,
    ADMIN,
    /** BFV Listing Partner app account, created by admin only (email + password login). */
    LISTING_PARTNER,
    /** Promo Partner / Content Creator coupon account, created by Super Admin only (email + temp password login). */
    PROMO_PARTNER
}
