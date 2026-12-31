package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.PricingPreviewRequest;
import com.bookfarmvilla.dto.request.PricingSettingsRequest;
import com.bookfarmvilla.dto.request.SpecialPricingRuleRequest;
import com.bookfarmvilla.dto.response.PeakPricingQuoteResponse;
import com.bookfarmvilla.dto.response.PricingSettingsResponse;
import com.bookfarmvilla.dto.response.SpecialPricingRuleResponse;
import com.bookfarmvilla.service.PeakPricingService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/admin/pricing")
public class AdminPeakPricingController {

    private final PeakPricingService peakPricingService;

    public AdminPeakPricingController(PeakPricingService peakPricingService) {
        this.peakPricingService = peakPricingService;
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<PricingSettingsResponse> getSettings() {
        return ResponseEntity.ok(peakPricingService.getSettings());
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<PricingSettingsResponse> updateSettings(
            @Valid @RequestBody PricingSettingsRequest request,
            Authentication authentication
    ) {
        String actor = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(peakPricingService.updateSettings(request, actor));
    }

    @GetMapping("/rules")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<List<SpecialPricingRuleResponse>> listRules(
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return ResponseEntity.ok(peakPricingService.listRules(active, search, from, to));
    }

    @GetMapping("/rules/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<SpecialPricingRuleResponse> getRuleById(@PathVariable String id) {
        return ResponseEntity.ok(peakPricingService.getRuleById(id));
    }

    @PostMapping("/rules")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<SpecialPricingRuleResponse> createRule(
            @Valid @RequestBody SpecialPricingRuleRequest request,
            Authentication authentication
    ) {
        String actor = authentication != null ? authentication.getName() : null;
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(peakPricingService.createRule(request, actor));
    }

    @PutMapping("/rules/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<SpecialPricingRuleResponse> updateRule(
            @PathVariable String id,
            @Valid @RequestBody SpecialPricingRuleRequest request,
            Authentication authentication
    ) {
        String actor = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(peakPricingService.updateRule(id, request, actor));
    }

    @DeleteMapping("/rules/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteRule(@PathVariable String id) {
        peakPricingService.deleteRule(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/preview")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<PeakPricingQuoteResponse> preview(
            @Valid @RequestBody PricingPreviewRequest request
    ) {
        return ResponseEntity.ok(peakPricingService.previewQuote(
                request.propertyId(),
                request.checkInDate(),
                request.checkOutDate()
        ));
    }
}
