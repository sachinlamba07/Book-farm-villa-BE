package com.bookfarmvilla.dto.request;

/**
 * Admin attaches (or clears, when both are null) a property's listing
 * referrer, who earns 1% of the venue amount on every booking. Give
 * userId when the listing partner has an account, phone when they have
 * not signed up yet (a phone matching an existing user links that user).
 */
public record SetListingReferrerRequest(
        String userId,
        String phone
) {
}
