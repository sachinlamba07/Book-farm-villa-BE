package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.AdminReferralSettingsRequest;
import com.bookfarmvilla.dto.request.CreateCreatorCouponRequest;
import com.bookfarmvilla.dto.request.SetListingReferrerRequest;
import com.bookfarmvilla.dto.response.AdminCreatorCouponResponse;
import com.bookfarmvilla.dto.response.AdminReferralSettingsResponse;
import com.bookfarmvilla.dto.response.ListingReferrerResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.service.MobileReferralService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin Refer &amp; Earn controls. ADMIN only (not STAFF): these set who
 * earns what percent, create money-off coupons, and attach the listing
 * referrer who earns 1% on every booking of a property.
 */
@RestController
@RequestMapping("/api/admin/referral")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReferralController {

    private final MobileReferralService referralService;

    public AdminReferralController(MobileReferralService referralService) {
        this.referralService = referralService;
    }

    /** Set a user's referral limit / unlimited / creator flag / percent. */
    @PutMapping("/users/{userId}/settings")
    public ResponseEntity<AdminReferralSettingsResponse> updateSettings(
            @PathVariable String userId,
            @RequestBody AdminReferralSettingsRequest request) {
        return ResponseEntity.ok(referralService.updateSettings(userId, request));
    }

    @PostMapping("/coupons")
    public ResponseEntity<AdminCreatorCouponResponse> createCoupon(
            @Valid @RequestBody CreateCreatorCouponRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(referralService.createCoupon(request));
    }

    @GetMapping("/coupons")
    public ResponseEntity<PageResponse<AdminCreatorCouponResponse>> listCoupons(
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(referralService.listCoupons(pageable));
    }

    @PostMapping("/coupons/{id}/deactivate")
    public ResponseEntity<AdminCreatorCouponResponse> deactivateCoupon(@PathVariable String id) {
        return ResponseEntity.ok(referralService.deactivateCoupon(id));
    }

    /** Attach/clear a property's listing referrer (both fields null clears). */
    @PutMapping("/properties/{propertyId}/listing-referrer")
    public ResponseEntity<ListingReferrerResponse> setListingReferrer(
            @PathVariable String propertyId,
            @RequestBody SetListingReferrerRequest request) {
        return ResponseEntity.ok(referralService.setListingReferrer(propertyId, request));
    }
}
