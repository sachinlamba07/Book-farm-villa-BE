package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.JoinWaitlistRequest;
import com.bookfarmvilla.dto.response.WaitlistEntryResponse;
import com.bookfarmvilla.service.DateWaitlistService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Cancel-date waitlist for the customer app. The JWT principal is the
 * user id (see JwtAuthFilter); every entry is scoped to that user, so a
 * customer only ever sees and removes their own entries. Joining is
 * idempotent: a duplicate join returns the existing entry.
 */
@RestController
@RequestMapping("/api/mobile/waitlist")
@PreAuthorize("isAuthenticated()")
public class MobileWaitlistController {

    private final DateWaitlistService waitlistService;

    public MobileWaitlistController(DateWaitlistService waitlistService) {
        this.waitlistService = waitlistService;
    }

    @PostMapping
    public ResponseEntity<WaitlistEntryResponse> join(
            Authentication authentication,
            @Valid @RequestBody JoinWaitlistRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(waitlistService.join(authentication.getName(), request));
    }

    @GetMapping
    public ResponseEntity<List<WaitlistEntryResponse>> listOwn(Authentication authentication) {
        return ResponseEntity.ok(waitlistService.listOwn(authentication.getName()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> removeOwn(
            Authentication authentication,
            @PathVariable String id) {
        waitlistService.removeOwn(authentication.getName(), id);
        return ResponseEntity.noContent().build();
    }
}
