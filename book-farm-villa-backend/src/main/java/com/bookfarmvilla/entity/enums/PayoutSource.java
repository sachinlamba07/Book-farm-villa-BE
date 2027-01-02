package com.bookfarmvilla.entity.enums;

/**
 * Which earning wallet a payout request draws from.
 * Stored as NULL on legacy pre-V38 rows ("Source not recorded").
 */
public enum PayoutSource {
    LISTING,
    PROMO
}
