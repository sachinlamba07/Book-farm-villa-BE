package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.response.AdminSupportTicketResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.entity.enums.SupportTicketMode;
import com.bookfarmvilla.entity.enums.SupportTicketStatus;
import com.bookfarmvilla.service.SupportTicketService;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin support queue: RECEIVED -> IN_PROGRESS -> RESOLVED. ADMIN and
 * STAFF both handle tickets (like bookings); resolving records the
 * logged-in team member's id and name on the ticket. Cancellation
 * tickets are actioned by cancelling the booking from the existing
 * admin booking flow - this controller never cancels a booking itself.
 */
@RestController
@RequestMapping("/api/admin/support/tickets")
@PreAuthorize("hasAnyRole('ADMIN','STAFF')")
public class AdminSupportController {

    private final SupportTicketService supportTicketService;

    public AdminSupportController(SupportTicketService supportTicketService) {
        this.supportTicketService = supportTicketService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<AdminSupportTicketResponse>> list(
            @RequestParam(required = false) SupportTicketStatus status,
            @RequestParam(required = false) SupportTicketMode mode,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(supportTicketService.listForAdmin(status, mode, pageable));
    }

    @PostMapping("/{id}/in-progress")
    public ResponseEntity<AdminSupportTicketResponse> inProgress(@PathVariable String id) {
        return ResponseEntity.ok(supportTicketService.markInProgress(id));
    }

    @PostMapping("/{id}/resolved")
    public ResponseEntity<AdminSupportTicketResponse> resolved(
            Authentication authentication,
            @PathVariable String id) {
        return ResponseEntity.ok(
                supportTicketService.markResolved(id, authentication.getName()));
    }
}
