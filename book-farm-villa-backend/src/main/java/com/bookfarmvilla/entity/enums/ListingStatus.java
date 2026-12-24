package com.bookfarmvilla.entity.enums;

/**
 * Generic active/inactive status, shared by Property and Vendor listings.
 */
public enum ListingStatus {
    ACTIVE,
    INACTIVE,
    /** Partner-submitted listing waiting for team approval (mobile app). */
    PENDING_APPROVAL,
    /** Partner-submitted listing rejected by the team; data is retained. */
    REJECTED
}
