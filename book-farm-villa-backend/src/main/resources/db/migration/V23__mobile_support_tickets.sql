-- Mobile app support tickets (Slice 5): one new table only, nothing
-- existing is changed. The same login can raise tickets as a customer
-- and as a partner; `mode` keeps the two lists separate even for the
-- same user. Cancellation is requested through a ticket (topic
-- 'CANCELLATION', customer mode, own CONFIRMED booking compulsory,
-- enforced in SupportTicketService) - there is no direct booking-cancel
-- endpoint for customers; the team cancels from admin after reading the
-- ticket. Status flow: RECEIVED -> IN_PROGRESS -> RESOLVED; the ticket
-- owner can reopen a resolved ticket back to RECEIVED. Resolving
-- records who resolved it (admin id + name snapshot) and when.
-- Resolved tickets are auto-deleted 72 hours after resolved_at by
-- SupportTicketService.cleanupResolvedTickets(); the project has no
-- scheduler yet (@EnableScheduling is not present), so that method is
-- not called automatically until scheduling is added - see
-- MOBILE_BACKEND_PLAN.md. Open tickets are never auto-deleted.
CREATE TABLE support_tickets (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL REFERENCES users(id),
    mode VARCHAR(20) NOT NULL,
    topic VARCHAR(60) NOT NULL,
    message TEXT NOT NULL,
    booking_id VARCHAR(36) REFERENCES bookings(id) ON DELETE SET NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'RECEIVED',
    resolved_at TIMESTAMP WITH TIME ZONE,
    resolved_by_user_id VARCHAR(36) REFERENCES users(id) ON DELETE SET NULL,
    resolved_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_support_tickets_mode CHECK (mode IN ('CUSTOMER', 'PARTNER')),
    CONSTRAINT chk_support_tickets_status CHECK (
        status IN ('RECEIVED', 'IN_PROGRESS', 'RESOLVED')),
    CONSTRAINT chk_support_tickets_resolved CHECK (
        (status = 'RESOLVED') = (resolved_at IS NOT NULL))
);

CREATE INDEX idx_support_tickets_user_mode ON support_tickets(user_id, mode);
CREATE INDEX idx_support_tickets_status_created ON support_tickets(status, created_at);
CREATE INDEX idx_support_tickets_booking_id ON support_tickets(booking_id);
CREATE INDEX idx_support_tickets_status_resolved_at ON support_tickets(status, resolved_at);
