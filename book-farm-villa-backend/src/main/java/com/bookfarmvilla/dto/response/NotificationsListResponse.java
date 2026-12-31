package com.bookfarmvilla.dto.response;

import java.util.List;

/**
 * Exact response shape for GET /api/mobile/notifications.
 */
public record NotificationsListResponse(
        List<InAppNotificationResponse> notifications,
        long unreadCount
) {
}
