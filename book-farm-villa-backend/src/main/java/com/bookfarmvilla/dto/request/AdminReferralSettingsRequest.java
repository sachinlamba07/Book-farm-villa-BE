package com.bookfarmvilla.dto.request;

import java.math.BigDecimal;

/**
 * Admin sets a user's referral limit / unlimited / creator flag / earning
 * percent. Null fields keep their current value. Setting creator=true
 * also makes the user unlimited unless unlimited is explicitly false.
 */
public record AdminReferralSettingsRequest(
        Integer referralLimit,
        Boolean unlimited,
        Boolean creator,
        BigDecimal earningPercent
) {
}
