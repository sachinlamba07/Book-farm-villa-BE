package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.CreatePayoutRequest;
import com.bookfarmvilla.dto.request.PayoutDetailsRequest;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.PartnerEarningsResponse;
import com.bookfarmvilla.dto.response.PartnerPayoutResponse;
import com.bookfarmvilla.dto.response.PayoutDetailsResponse;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.service.PartnerMoneyService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mobile app Partner Mode money: own earnings, payout details and payout
 * requests. The JWT principal is the user id (see JwtAuthFilter); everything
 * is scoped to that partner in PartnerMoneyService, and account details are
 * masked in every response here.
 */
@RestController
@RequestMapping("/api/mobile/partner")
@PreAuthorize("isAuthenticated()")
public class MobilePartnerMoneyController {

    private final PartnerMoneyService partnerMoneyService;

    public MobilePartnerMoneyController(PartnerMoneyService partnerMoneyService) {
        this.partnerMoneyService = partnerMoneyService;
    }

    @GetMapping("/earnings")
    public ResponseEntity<PartnerEarningsResponse> earnings(
            Authentication authentication,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(partnerMoneyService.getEarnings(authentication.getName(), pageable));
    }

    @GetMapping("/payout-details")
    public ResponseEntity<PayoutDetailsResponse> payoutDetails(Authentication authentication) {
        return ResponseEntity.ok(partnerMoneyService.getPayoutDetails(authentication.getName()));
    }

    @PutMapping("/payout-details")
    public ResponseEntity<PayoutDetailsResponse> savePayoutDetails(
            Authentication authentication,
            @Valid @RequestBody PayoutDetailsRequest request) {
        return ResponseEntity.ok(partnerMoneyService.savePayoutDetails(authentication.getName(), request));
    }

    @PostMapping("/payouts")
    public ResponseEntity<PartnerPayoutResponse> requestPayout(
            Authentication authentication,
            @Valid @RequestBody CreatePayoutRequest request) {
        PartnerPayoutResponse created =
                partnerMoneyService.requestPayout(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/payouts")
    public ResponseEntity<PageResponse<PartnerPayoutResponse>> ownPayouts(
            Authentication authentication,
            @RequestParam(required = false) String source,
            @PageableDefault(size = 20) Pageable pageable) {
        PayoutSource parsedSource = PartnerMoneyService.parseOptionalSource(source);
        return ResponseEntity.ok(
                partnerMoneyService.listOwnPayouts(authentication.getName(), parsedSource, pageable));
    }
}
