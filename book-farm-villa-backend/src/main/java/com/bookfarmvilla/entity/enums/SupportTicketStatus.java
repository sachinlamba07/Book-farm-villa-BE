package com.bookfarmvilla.entity.enums;

/**
 * Support ticket flow: RECEIVED -> IN_PROGRESS -> RESOLVED (admin side).
 * The ticket owner can reopen a RESOLVED ticket back to RECEIVED.
 * Resolved tickets are auto-deleted 72 hours after resolution; open
 * tickets are never auto-deleted.
 */
public enum SupportTicketStatus {
    RECEIVED,
    IN_PROGRESS,
    RESOLVED
}
