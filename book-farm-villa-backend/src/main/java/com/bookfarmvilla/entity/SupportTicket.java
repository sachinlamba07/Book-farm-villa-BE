package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.SupportTicketMode;
import com.bookfarmvilla.entity.enums.SupportTicketStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A mobile app support ticket (Slice 5, new table {@code support_tickets}).
 *
 * One login works as customer and partner, so {@code mode} separates the
 * two ticket lists for the same user. Cancellation is requested through a
 * ticket with topic {@code CANCELLATION} (customer mode only, own
 * CONFIRMED booking compulsory - enforced in SupportTicketService); there
 * is no direct customer booking-cancel endpoint, the team cancels from
 * admin. {@code resolvedByName} is a snapshot so the app can keep showing
 * "Resolved by: &lt;name&gt;" even if the admin account is later removed
 * ({@code resolved_by_user_id} is ON DELETE SET NULL).
 */
@Entity
@Table(name = "support_tickets")
@Getter
@Setter
@NoArgsConstructor
public class SupportTicket extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 20)
    private SupportTicketMode mode;

    /** App topic chip / label, e.g. CANCELLATION, PAYMENT, OTHER. */
    @Column(name = "topic", nullable = false, length = 60)
    private String topic;

    @Column(name = "message", nullable = false, columnDefinition = "TEXT")
    private String message;

    /** Optional linked booking; compulsory for cancellation tickets. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SupportTicketStatus status = SupportTicketStatus.RECEIVED;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resolved_by_user_id")
    private User resolvedByUser;

    @Column(name = "resolved_by_name", length = 255)
    private String resolvedByName;
}
