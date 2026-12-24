package com.bookfarmvilla.entity.enums;

/**
 * Lifecycle of a payout request. REQUESTED and PAID deduct from the
 * partner's available balance; FAILED does not, so a failed payout returns
 * its amount to the available balance.
 */
public enum PayoutStatus {
    REQUESTED,
    PAID,
    FAILED
}
