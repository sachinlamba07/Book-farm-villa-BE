package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.MobilePartnerPropertyRequest;
import com.bookfarmvilla.dto.request.PartnerPropertyPriceRequest;
import com.bookfarmvilla.dto.response.MobilePartnerBookingResponse;
import com.bookfarmvilla.dto.response.UploadSignatureResponse;
import com.bookfarmvilla.service.CloudinaryUploadService;
import jakarta.validation.Valid;
import com.bookfarmvilla.dto.response.MobilePartnerPropertyResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.service.MobilePartnerService;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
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
    private final CloudinaryUploadService uploadService;

    public MobilePartnerController(MobilePartnerService mobilePartnerService,
                                   CloudinaryUploadService uploadService) {
        this.mobilePartnerService = mobilePartnerService;
        this.uploadService = uploadService;
    }

    /** Partner submits a property; it lands in Admin Waiting for Approval. */
    @PostMapping("/properties")
    public ResponseEntity<MobilePartnerPropertyResponse> createOwnProperty(
            Authentication authentication,
            @Valid @RequestBody MobilePartnerPropertyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mobilePartnerService.createOwnProperty(authentication.getName(), request));
    }

    /** Partner edits their own property (code/status rules in service). */
    @PutMapping("/properties/{id}")
    public ResponseEntity<MobilePartnerPropertyResponse> updateOwnProperty(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody MobilePartnerPropertyRequest request) {
        return ResponseEntity.ok(
                mobilePartnerService.updateOwnProperty(authentication.getName(), id, request));
    }

    /** Partner changes only the price (weekday + weekend) of their own property. */
    @PatchMapping("/properties/{id}/price")
    public ResponseEntity<MobilePartnerPropertyResponse> updateOwnPropertyPrice(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody PartnerPropertyPriceRequest request) {
        return ResponseEntity.ok(
                mobilePartnerService.updateOwnPropertyPrice(authentication.getName(), id, request));
    }

    /** Signed Cloudinary upload for partner property photos (image/video). */
    @PostMapping("/uploads/signature")
    public ResponseEntity<UploadSignatureResponse> uploadSignature(@RequestParam String resourceType) {
        return ResponseEntity.ok(uploadService.signPartnerMedia(resourceType));
    }

    @GetMapping("/properties")
    public ResponseEntity<PageResponse<MobilePartnerPropertyResponse>> listOwnProperties(
            Authentication authentication,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(mobilePartnerService.listOwnProperties(authentication.getName(), pageable));
    }

    /** Partner Accept Booking (seen it). No Reject option. */
    @PostMapping("/bookings/{id}/accept")
    public ResponseEntity<MobilePartnerBookingResponse> acceptOwnBooking(
            Authentication authentication, @PathVariable String id) {
        return ResponseEntity.ok(mobilePartnerService.acceptOwnBooking(authentication.getName(), id));
    }

    /** Partner Check-in on the booking day, own property only. */
    @PostMapping("/bookings/{id}/check-in")
    public ResponseEntity<MobilePartnerBookingResponse> checkInOwnBooking(
            Authentication authentication, @PathVariable String id) {
        return ResponseEntity.ok(mobilePartnerService.checkInOwnBooking(authentication.getName(), id));
    }

    /** Partner Check-out: completes the booking, locked money opens +12h. */
    @PostMapping("/bookings/{id}/check-out")
    public ResponseEntity<MobilePartnerBookingResponse> checkOutOwnBooking(
            Authentication authentication, @PathVariable String id) {
        return ResponseEntity.ok(mobilePartnerService.checkOutOwnBooking(authentication.getName(), id));
    }

    @GetMapping("/bookings")
    public ResponseEntity<PageResponse<MobilePartnerBookingResponse>> listOwnBookings(
            Authentication authentication,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(mobilePartnerService.listOwnBookings(authentication.getName(), pageable));
    }
}
