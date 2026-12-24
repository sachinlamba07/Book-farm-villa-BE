package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.LinkPropertyOwnerRequest;
import com.bookfarmvilla.dto.response.AdminPropertyOwnerResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.service.MobilePartnerService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin owner-linking for old website properties: link a property to a
 * partner login by mobile number so the partner sees it in Partner Mode
 * (calendar + price update). Additive endpoints for the official Admin
 * frontend; existing property APIs are untouched.
 */
@RestController
@RequestMapping("/api/admin/properties")
@PreAuthorize("hasRole('ADMIN')")
public class AdminPropertyOwnerController {

    private final MobilePartnerService mobilePartnerService;

    public AdminPropertyOwnerController(MobilePartnerService mobilePartnerService) {
        this.mobilePartnerService = mobilePartnerService;
    }

    /** Properties not yet linked to any partner login. */
    @GetMapping("/unassigned")
    public ResponseEntity<PageResponse<AdminPropertyOwnerResponse>> unassigned(
            @PageableDefault(size = 50) Pageable pageable) {
        return ResponseEntity.ok(mobilePartnerService.listUnassignedProperties(pageable));
    }

    /** Link (or re-link) a property to a partner mobile number. */
    @PostMapping("/{id}/link-owner")
    public ResponseEntity<AdminPropertyOwnerResponse> linkOwner(
            @PathVariable String id,
            @Valid @RequestBody LinkPropertyOwnerRequest request) {
        return ResponseEntity.ok(mobilePartnerService.linkPropertyOwner(id, request));
    }
}
