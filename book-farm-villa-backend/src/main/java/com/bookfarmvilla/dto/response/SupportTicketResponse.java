package com.bookfarmvilla.dto.response;

import com.bookfarmvilla.entity.enums.SupportTicketMode;
import com.bookfarmvilla.entity.enums.SupportTicketStatus;

import java.time.Instant;

/**
 * Own support ticket as shown in the app. resolvedByAdminId /
 * resolvedByAdminName are set only once the team resolves the ticket
 * ("Resolved by: &lt;name&gt;"), and cleared again if the owner reopens it.
 */
public record SupportTicketResponse(
        String id,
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
