package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.MobileBookingRequest;
import com.bookfarmvilla.dto.response.MobileBookingResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.service.MobileBookingService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * Mobile app customer bookings. The JWT principal is the user id
 * (see JwtAuthFilter); every query is scoped to that user in
 * MobileBookingService. No cancel endpoint by design - cancellation is via
 * support ticket, handled by the team.
 */
@RestController
@RequestMapping("/api/mobile/bookings")
@PreAuthorize("isAuthenticated()")
public class MobileBookingController {

    private final MobileBookingService mobileBookingService;

    public MobileBookingController(MobileBookingService mobileBookingService) {
        this.mobileBookingService = mobileBookingService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<MobileBookingResponse>> listOwnBookings(
            Authentication authentication,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(mobileBookingService.listOwnBookings(authentication.getName(), pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<MobileBookingResponse> getOwnBooking(
            Authentication authentication,
            @PathVariable String id) {
        return ResponseEntity.ok(mobileBookingService.getOwnBooking(authentication.getName(), id));
    }

    @PostMapping
    public ResponseEntity<MobileBookingResponse> createBooking(
            Authentication authentication,
            @Valid @RequestBody MobileBookingRequest request) {
        MobileBookingResponse created = mobileBookingService.createBooking(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
