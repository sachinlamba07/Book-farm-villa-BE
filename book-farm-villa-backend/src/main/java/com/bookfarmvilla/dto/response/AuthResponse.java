package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.Role;

public record AuthResponse(
        String token,
        String userId,
        String name,
        String email,
        Role role,
        /** Mobile number on the account (null if none); listing partner app needs it. */
        String mobile,
        /** Listing partner profile photo data URI; null for other roles. */
        String profilePhoto
) {
}
