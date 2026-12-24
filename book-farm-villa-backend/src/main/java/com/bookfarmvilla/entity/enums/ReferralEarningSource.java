package com.bookfarmvilla.entity.enums;

/**
 * Where a mobile Refer &amp; Earn earning came from. One row per
 * (booking, source), so a single booking can pay a referrer, a coupon
 * creator and a listing referrer at the same time.
 */
public enum ReferralEarningSource {
    /** Referred friend's first booking: referrer's percent (default 2%). */
    REFERRAL,
    /** Creator coupon redeemed on the booking: creator's percent (default 2%). */
    CREATOR_COUPON,
    /** Property's listing referrer: 1% on every booking of that property. */
    LISTING
}
