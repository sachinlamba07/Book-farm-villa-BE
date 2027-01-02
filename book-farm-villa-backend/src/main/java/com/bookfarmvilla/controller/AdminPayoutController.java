package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.PayoutFailedRequest;
import com.bookfarmvilla.dto.request.PayoutPaidRequest;
import com.bookfarmvilla.dto.response.AdminPayoutResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.entity.enums.PayoutStatus;
import com.bookfarmvilla.service.PartnerMoneyService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin payout queue. ADMIN only (not STAFF, unlike most admin reads):
 * these responses carry partners' full bank account numbers / UPI ids,
 * which only the top admin role should see, and marking a payout paid
 * moves real money.
 */
@RestController
@RequestMapping("/api/admin/payouts")
@PreAuthorize("hasRole('ADMIN')")
public class AdminPayoutController {

    private final PartnerMoneyService partnerMoneyService;

    public AdminPayoutController(PartnerMoneyService partnerMoneyService) {
        this.partnerMoneyService = partnerMoneyService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<AdminPayoutResponse>> list(
            @RequestParam(required = false) PayoutStatus status,
            @RequestParam(required = false) String source,
            @PageableDefault(size = 20) Pageable pageable) {
        PayoutSource parsedSource = PartnerMoneyService.parseOptionalSource(source);
        return ResponseEntity.ok(partnerMoneyService.listPayoutsForAdmin(status, parsedSource, pageable));
    }

    @PostMapping("/{id}/paid")
    public ResponseEntity<AdminPayoutResponse> paid(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody(required = false) PayoutPaidRequest request) {
        String remark = request != null ? request.remark() : null;
        return ResponseEntity.ok(partnerMoneyService.markPaid(id, authentication.getName(), remark));
    }

    @PostMapping("/{id}/failed")
    public ResponseEntity<AdminPayoutResponse> failed(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody PayoutFailedRequest request) {
        return ResponseEntity.ok(
                partnerMoneyService.markFailed(id, authentication.getName(), request.remark()));
    }
}
