package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.CreateSupportTicketRequest;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.SupportTicketResponse;
import com.bookfarmvilla.entity.enums.SupportTicketMode;
import com.bookfarmvilla.service.SupportTicketService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mobile app support tickets. The JWT principal is the user id (see
 * JwtAuthFilter); tickets are scoped to that user and to the mode they
 * were raised in, so customer and partner lists stay separate for the
 * same login. Cancellation is requested here (topic CANCELLATION, own
 * confirmed booking compulsory) - there is no direct cancel endpoint.
 */
@RestController
@RequestMapping("/api/mobile/support/tickets")
@PreAuthorize("isAuthenticated()")
public class MobileSupportController {

    private final SupportTicketService supportTicketService;

    public MobileSupportController(SupportTicketService supportTicketService) {
        this.supportTicketService = supportTicketService;
    }

    @PostMapping
    public ResponseEntity<SupportTicketResponse> create(
            Authentication authentication,
            @Valid @RequestBody CreateSupportTicketRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(supportTicketService.createTicket(authentication.getName(), request));
    }

    @GetMapping
    public ResponseEntity<PageResponse<SupportTicketResponse>> listOwn(
            Authentication authentication,
            @RequestParam SupportTicketMode mode,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(
                supportTicketService.listOwnTickets(authentication.getName(), mode, pageable));
    }

    @PostMapping("/{id}/reopen")
    public ResponseEntity<SupportTicketResponse> reopen(
            Authentication authentication,
            @PathVariable String id) {
        return ResponseEntity.ok(
                supportTicketService.reopenTicket(authentication.getName(), id));
    }
}
