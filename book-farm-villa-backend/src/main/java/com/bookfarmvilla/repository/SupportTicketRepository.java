package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.SupportTicket;
import com.bookfarmvilla.entity.enums.SupportTicketMode;
import com.bookfarmvilla.entity.enums.SupportTicketStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, String> {

    /** Own tickets for one mode only - customer and partner lists stay separate. */
    @EntityGraph(attributePaths = {"user", "booking", "resolvedByUser"})
    Page<SupportTicket> findByUser_IdAndModeOrderByCreatedAtDesc(
            String userId, SupportTicketMode mode, Pageable pageable);

    /** A ticket only if it belongs to the logged-in user (reopen). */
    @EntityGraph(attributePaths = {"user", "booking", "resolvedByUser"})
    Optional<SupportTicket> findByIdAndUser_Id(String id, String userId);

    @EntityGraph(attributePaths = {"user", "booking", "resolvedByUser"})
    Page<SupportTicket> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"user", "booking", "resolvedByUser"})
    Page<SupportTicket> findByStatusOrderByCreatedAtDesc(
            SupportTicketStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "booking", "resolvedByUser"})
    Page<SupportTicket> findByModeOrderByCreatedAtDesc(
            SupportTicketMode mode, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "booking", "resolvedByUser"})
    Page<SupportTicket> findByStatusAndModeOrderByCreatedAtDesc(
            SupportTicketStatus status, SupportTicketMode mode, Pageable pageable);

    /**
     * Auto-delete resolved tickets older than the cutoff (resolved_at +
     * 72 hours). Open tickets have resolved_at NULL and never match.
     */
    @Modifying
    @Query("delete from SupportTicket ticket "
            + "where ticket.status = com.bookfarmvilla.entity.enums.SupportTicketStatus.RESOLVED "
            + "and ticket.resolvedAt < :cutoff")
    int deleteResolvedBefore(@Param("cutoff") Instant cutoff);
}
