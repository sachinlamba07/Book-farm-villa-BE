package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Create a BFV Listing Partner account: public sign-up (WAITING) or
 * ADMIN creation. Photos are data-URI/base64 JPEG/PNG; sign-up makes
 * both compulsory (enforced in the service), admin creation optional.
 * Aadhaar image is stored privately and never returned publicly.
 */
public record CreateListingPartnerRequest(
        @NotBlank(message = "Name is required")
        String name,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        String email,

        @NotBlank(message = "Mobile is required")
        String mobile,

        @NotBlank(message = "Password is required")
        @Size(min = 8, message = "Password must be at least 8 characters")
        String password,

        /** Aadhaar card FRONT photo (data URI, image only). Compulsory on sign-up. */
        String aadhaarImage,

        /** Aadhaar card BACK photo (data URI, image only). Compulsory on sign-up. */
        String aadhaarBackImage,

        /** Profile photo (data URI). Compulsory on sign-up. */
        String profilePhoto,

        /** Police Verification PDF (data URI). Compulsory on sign-up. */
        String policeVerificationImage
) {
    /** Old 7-field shape (admin tools/tests): no Aadhaar back document. */
    public CreateListingPartnerRequest(String name, String email, String mobile,
                                       String password, String aadhaarImage,
                                       String profilePhoto, String policeVerificationImage) {
        this(name, email, mobile, password, aadhaarImage, null,
                profilePhoto, policeVerificationImage);
    }
}
