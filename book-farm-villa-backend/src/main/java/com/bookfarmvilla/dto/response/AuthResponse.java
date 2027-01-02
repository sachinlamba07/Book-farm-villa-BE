package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.Role;

import java.util.List;

public record AuthResponse(
        String token,
        String userId,
        String name,
        String email,
        Role role,
        /** Mobile number on the account (null if none); listing partner app needs it. */
        String mobile,
        /** Listing partner profile photo data URI; null for other roles. */
        String profilePhoto,
        /** True when user logged in with a temporary password and must change it first. */
        boolean mustChangePassword,
        /** Effective partner roles (e.g. ["LISTING_PARTNER", "PROMO_PARTNER"] when user holds both). */
        List<String> roles
) {
    /** Backwards-compatible constructor for existing callers/tests. */
    public AuthResponse(
            String token,
            String userId,
            String name,
            String email,
            Role role,
            String mobile,
            String profilePhoto,
            boolean mustChangePassword
    ) {
        this(token, userId, name, email, role, mobile, profilePhoto, mustChangePassword,
                role != null ? List.of(role.name()) : List.of());
    }

    public static List<String> resolveRoles(Role role, boolean promoPartnerEnabled) {
        if (role == null) {
            return promoPartnerEnabled ? List.of(Role.PROMO_PARTNER.name()) : List.of();
        }
        if (promoPartnerEnabled && role != Role.PROMO_PARTNER) {
            return List.of(role.name(), Role.PROMO_PARTNER.name());
        }
        return List.of(role.name());
    }
}
