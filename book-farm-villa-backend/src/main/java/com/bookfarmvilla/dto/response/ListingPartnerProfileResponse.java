package com.bookfarmvilla.dto.response;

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
        boolean mustChangePassword
) {
}
