package com.bookfarmvilla.dto.response;

import java.time.Instant;

/**
 * Single notification item inside GET /api/mobile/notifications.
 * Exact field names required by the existing app.
 */
public record InAppNotificationResponse(
        String id,
        String type,
        String title,
        String body,
        String targetType,
        String targetId,
        boolean read,
        Instant createdAt
) {
}
