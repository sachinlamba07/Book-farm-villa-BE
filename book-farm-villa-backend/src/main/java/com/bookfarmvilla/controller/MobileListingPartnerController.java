package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.ListingPartnerPropertyRequest;
import com.bookfarmvilla.dto.response.ListingPartnerBookingHistoryResponse;
import com.bookfarmvilla.dto.response.ListingPartnerPropertyResponse;
import com.bookfarmvilla.service.ListingPartnerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * BFV Listing Partner app. Login is the existing POST /api/auth/login
 * (email + password, role LISTING_PARTNER); the JWT principal is the
 * user id and every list is scoped to that listing partner. Support
 * tickets use the existing /api/mobile/support/tickets with mode LISTING.
 */
@RestController
@RequestMapping("/api/mobile/listing-partner")
@PreAuthorize("hasRole('LISTING_PARTNER')")
public class MobileListingPartnerController {

    private final ListingPartnerService listingPartnerService;

    public MobileListingPartnerController(ListingPartnerService listingPartnerService) {
        this.listingPartnerService = listingPartnerService;
    }

    /** Submit a property; it lands in Admin Waiting for Approval. */
    @PostMapping("/properties")
    public ResponseEntity<ListingPartnerPropertyResponse> submitProperty(
            Authentication authentication,
            @Valid @RequestBody ListingPartnerPropertyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(listingPartnerService.submitProperty(authentication.getName(), request));
    }

    /** Properties this listing partner listed, newest first. */
    @GetMapping("/properties")
    public ResponseEntity<List<ListingPartnerPropertyResponse>> listOwnProperties(
            Authentication authentication) {
        return ResponseEntity.ok(listingPartnerService.listOwnProperties(authentication.getName()));
    }

    /** Bookings on my listed properties with the 1% earning. */
    @GetMapping("/booking-history")
    public ResponseEntity<List<ListingPartnerBookingHistoryResponse>> bookingHistory(
            Authentication authentication) {
        return ResponseEntity.ok(listingPartnerService.bookingHistory(authentication.getName()));
    }
}
