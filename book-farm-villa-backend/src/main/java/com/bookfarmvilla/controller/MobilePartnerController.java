package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.response.MobilePartnerBookingResponse;
import com.bookfarmvilla.dto.response.MobilePartnerPropertyResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.service.MobilePartnerService;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mobile app Partner Mode. The JWT principal is the user id
 * (see JwtAuthFilter); properties/bookings are scoped to that partner in
 * MobilePartnerService. Any logged-in user may call these - a user with no
 * assigned properties simply gets empty lists.
 */
@RestController
@RequestMapping("/api/mobile/partner")
@PreAuthorize("isAuthenticated()")
public class MobilePartnerController {

    private final MobilePartnerService mobilePartnerService;

    public MobilePartnerController(MobilePartnerService mobilePartnerService) {
        this.mobilePartnerService = mobilePartnerService;
    }

    @GetMapping("/properties")
    public ResponseEntity<PageResponse<MobilePartnerPropertyResponse>> listOwnProperties(
            Authentication authentication,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(mobilePartnerService.listOwnProperties(authentication.getName(), pageable));
    }

    @GetMapping("/bookings")
    public ResponseEntity<PageResponse<MobilePartnerBookingResponse>> listOwnBookings(
            Authentication authentication,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(mobilePartnerService.listOwnBookings(authentication.getName(), pageable));
    }
}
