package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.UpdateWaitlistStatusRequest;
import com.bookfarmvilla.dto.response.AdminWaitlistEntryResponse;
import com.bookfarmvilla.service.DateWaitlistService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Admin cancel-date waitlist. After cancelling a booking the team reads
 * this list, informs the waiting customer manually (Phase 1 - no
 * automatic push yet) and marks the entry NOTIFIED, or CLOSED when it
 * no longer applies. Admin role only, like the other admin controllers;
 * SecurityConfig already requires a login for everything else.
 */
@RestController
@RequestMapping("/api/admin/waitlist")
@PreAuthorize("hasRole('ADMIN')")
public class AdminWaitlistController {

    private final DateWaitlistService waitlistService;

    public AdminWaitlistController(DateWaitlistService waitlistService) {
        this.waitlistService = waitlistService;
    }

    @GetMapping
    public ResponseEntity<List<AdminWaitlistEntryResponse>> list() {
        return ResponseEntity.ok(waitlistService.listForAdmin());
    }

    @PatchMapping("/{id}")
    public ResponseEntity<AdminWaitlistEntryResponse> updateStatus(
            @PathVariable String id,
            @Valid @RequestBody UpdateWaitlistStatusRequest request) {
        return ResponseEntity.ok(waitlistService.updateStatus(id, request));
    }
}
