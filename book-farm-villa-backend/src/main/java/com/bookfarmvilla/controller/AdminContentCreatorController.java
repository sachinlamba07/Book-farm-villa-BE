package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.ContentCreatorRequest;
import com.bookfarmvilla.dto.response.ContentCreatorDetailResponse;
import com.bookfarmvilla.dto.response.ContentCreatorSummaryResponse;
import com.bookfarmvilla.dto.response.ContentCreatorTempPasswordResponse;
import com.bookfarmvilla.service.PromoPartnerService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Super Admin Content Creator / Promo Partner management.
 * Restricted strictly to Role.ADMIN (never STAFF / normal admin / customer).
 */
@RestController
@RequestMapping("/api/admin/content-creators")
@PreAuthorize("hasRole('ADMIN')")
public class AdminContentCreatorController {

    private final PromoPartnerService promoPartnerService;

    public AdminContentCreatorController(PromoPartnerService promoPartnerService) {
        this.promoPartnerService = promoPartnerService;
    }

    @GetMapping
    public ResponseEntity<List<ContentCreatorSummaryResponse>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String mobile) {
        String effective = (mobile != null && !mobile.isBlank()) ? mobile : search;
        return ResponseEntity.ok(promoPartnerService.listCreators(effective));
    }

    @PostMapping
    public ResponseEntity<ContentCreatorSummaryResponse> create(
            @RequestBody ContentCreatorRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(promoPartnerService.createCreator(request, authentication.getName()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ContentCreatorDetailResponse> detail(@PathVariable String id) {
        return ResponseEntity.ok(promoPartnerService.getCreatorDetail(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ContentCreatorSummaryResponse> update(
            @PathVariable String id,
            @RequestBody ContentCreatorRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(promoPartnerService.updateCreator(id, request, authentication.getName()));
    }

    @PostMapping("/{id}/temporary-password")
    public ResponseEntity<ContentCreatorTempPasswordResponse> issueTemporaryPassword(
            @PathVariable String id,
            Authentication authentication) {
        return ResponseEntity.ok(promoPartnerService.issueTemporaryPassword(id, authentication.getName()));
    }
}
