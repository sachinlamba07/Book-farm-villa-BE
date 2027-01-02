package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.ChangePasswordRequest;
import com.bookfarmvilla.dto.response.PromoPartnerBookingHistoryResponse;
import com.bookfarmvilla.dto.response.PromoPartnerEarningsResponse;
import com.bookfarmvilla.dto.response.PromoPartnerProfileResponse;
import com.bookfarmvilla.service.PromoPartnerService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * BookFarmVilla Partner app — Promo Partner (Content Creator coupon 2%) section.
 * Accessible to standalone PROMO_PARTNER users AND dual-role LISTING_PARTNER +
 * PROMO_PARTNER users. Payout/withdraw reuses existing /api/mobile/partner/payout-*.
 */
@RestController
@RequestMapping("/api/mobile/promo-partner")
@PreAuthorize("hasRole('PROMO_PARTNER') or @promoAccess.isPromoPartner(authentication)")
public class MobilePromoPartnerController {

    private final PromoPartnerService promoPartnerService;

    public MobilePromoPartnerController(PromoPartnerService promoPartnerService) {
        this.promoPartnerService = promoPartnerService;
    }

    @GetMapping("/profile")
    public ResponseEntity<PromoPartnerProfileResponse> profile(Authentication authentication) {
        return ResponseEntity.ok(promoPartnerService.getProfile(authentication.getName()));
    }

    @GetMapping("/earnings")
    public ResponseEntity<PromoPartnerEarningsResponse> earnings(Authentication authentication) {
        return ResponseEntity.ok(promoPartnerService.getEarnings(authentication.getName()));
    }

    @GetMapping("/booking-history")
    public ResponseEntity<List<PromoPartnerBookingHistoryResponse>> bookingHistory(
            Authentication authentication) {
        return ResponseEntity.ok(promoPartnerService.getBookingHistory(authentication.getName()));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Map<String, Object>> changePassword(
            Authentication authentication,
            @Valid @RequestBody ChangePasswordRequest request) {
        return ResponseEntity.ok(promoPartnerService.changePassword(authentication.getName(), request));
    }
}
