package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.ApplyReferralCodeRequest;
import com.bookfarmvilla.dto.request.ValidateCouponRequest;
import com.bookfarmvilla.dto.response.ApplyReferralCodeResponse;
import com.bookfarmvilla.dto.response.CouponValidateResponse;
import com.bookfarmvilla.dto.response.MobileReferralResponse;
import com.bookfarmvilla.service.MobileReferralService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mobile app Refer &amp; Earn: own code/limit/earnings, applying a
 * friend's code, and checking a creator coupon. The JWT principal is
 * the user id (see JwtAuthFilter); everything is scoped to that user.
 * Withdrawal reuses the partner payout endpoints - available referral,
 * creator and listing earnings are part of that same balance.
 */
@RestController
@RequestMapping("/api/mobile/referral")
@PreAuthorize("isAuthenticated()")
public class MobileReferralController {

    private final MobileReferralService referralService;

    public MobileReferralController(MobileReferralService referralService) {
        this.referralService = referralService;
    }

    @GetMapping
    public ResponseEntity<MobileReferralResponse> myReferral(Authentication authentication) {
        return ResponseEntity.ok(referralService.getMyReferral(authentication.getName()));
    }

    @PostMapping("/apply-code")
    public ResponseEntity<ApplyReferralCodeResponse> applyCode(
            Authentication authentication,
            @Valid @RequestBody ApplyReferralCodeRequest request) {
        return ResponseEntity.ok(
                referralService.applyCode(authentication.getName(), request.code()));
    }

    @PostMapping("/coupon/validate")
    public ResponseEntity<CouponValidateResponse> validateCoupon(
            Authentication authentication,
            @Valid @RequestBody ValidateCouponRequest request) {
        return ResponseEntity.ok(
                referralService.validateCoupon(authentication.getName(), request.code()));
    }
}
