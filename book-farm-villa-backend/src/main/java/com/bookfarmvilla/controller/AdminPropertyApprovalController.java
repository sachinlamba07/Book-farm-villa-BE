package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.PropertyResponse;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.service.PropertyService;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
 * Waiting-for-approval queue for partner-submitted properties.
 * Approve makes the listing ACTIVE (visible on website + app);
 * reject marks it REJECTED and keeps the data.
 */
@RestController
@RequestMapping("/api/admin/properties")
@PreAuthorize("hasRole('ADMIN')")
public class AdminPropertyApprovalController {

    private final PropertyService propertyService;

    public AdminPropertyApprovalController(PropertyService propertyService) {
        this.propertyService = propertyService;
    }

    @GetMapping("/waiting")
    public ResponseEntity<PageResponse<PropertyResponse>> waiting(
            @PageableDefault(size = 50, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(propertyService.search(
                null, null, ListingStatus.PENDING_APPROVAL, null, null, pageable));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<PropertyResponse> approve(@PathVariable String id) {
        return ResponseEntity.ok(propertyService.setListingStatus(id, ListingStatus.ACTIVE));
    }

    /**
     * Reject with a reason: POST {"reason": "..."} - the reason is
     * shown to the submitting partner/listing partner in their app.
     * Body stays optional so the current Admin button does not break.
     */
    @PostMapping("/{id}/reject")
    public ResponseEntity<PropertyResponse> reject(@PathVariable String id,
            @RequestBody(required = false) RejectPropertyRequest request) {
        return ResponseEntity.ok(propertyService.setListingStatus(id, ListingStatus.REJECTED,
                request == null ? null : request.reason()));
    }

    public record RejectPropertyRequest(String reason) {
    }
}
