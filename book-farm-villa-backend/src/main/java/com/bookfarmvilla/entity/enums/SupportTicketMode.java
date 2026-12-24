package com.bookfarmvilla.entity.enums;

/**
 * Which side of the app a support ticket was raised from. One login is
 * both customer and partner, so the mode - not the user - separates the
 * customer ticket list from the partner ticket list.
 */
public enum SupportTicketMode {
    CUSTOMER,
    PARTNER,
    /** BFV Listing Partner app; kept separate from customer/partner lists. */
    LISTING
}
