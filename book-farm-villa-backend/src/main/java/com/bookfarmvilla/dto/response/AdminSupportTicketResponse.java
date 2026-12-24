package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.SupportTicketMode;
import com.bookfarmvilla.entity.enums.SupportTicketStatus;

import java.time.Instant;

/**
 * Support ticket for the admin queue: the app fields plus who raised it
 * (name/phone so the team can call back) and who resolved it.
 */
public record AdminSupportTicketResponse(
        String id,
        String userId,
        String userName,
        String userPhone,
        SupportTicketMode mode,
        String topic,
        String message,
        String bookingId,
        String bookingNumber,
        SupportTicketStatus status,
        Instant resolvedAt,
        String resolvedByAdminId,
        String resolvedByAdminName,
        Instant createdAt,
        Instant updatedAt
) {
}
