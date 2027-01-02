package com.bookfarmvilla.dto.response;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * BFV Listing Partner profile response (GET /api/mobile/listing-partner/profile).
 * Exact field names required by the existing app. Never contains Aadhaar,
 * Police Verification docs, password/hash, or bank/UPI details.
 */
public record ListingPartnerProfileResponse(
        String name,
        String mobile,
        String email,
        String profilePhoto,
        String partnerId,
        String verificationStatus,
        boolean mustChangePassword,
        /** Exact same Listing available balance checked on source=LISTING payout requests. */
        BigDecimal listingAvailableAmount
) {
    /** Backwards-compatible constructor for existing callers/tests. */
    public ListingPartnerProfileResponse(
            String name,
            String mobile,
            String email,
            String profilePhoto,
            String partnerId,
            String verificationStatus,
            boolean mustChangePassword
    ) {
        this(name, mobile, email, profilePhoto, partnerId, verificationStatus, mustChangePassword,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
    }
}
