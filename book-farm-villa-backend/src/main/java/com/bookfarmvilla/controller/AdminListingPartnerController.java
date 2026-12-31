package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.CreateListingPartnerRequest;
import com.bookfarmvilla.dto.request.ResetListingPartnerPasswordRequest;
import com.bookfarmvilla.dto.response.IssueTemporaryPasswordResponse;
import com.bookfarmvilla.dto.response.ListingPartnerAccountResponse;
import com.bookfarmvilla.dto.response.PasswordResetRequestResponse;
import com.bookfarmvilla.entity.enums.PasswordResetRequestStatus;
import com.bookfarmvilla.service.ListingPartnerPasswordService;
import com.bookfarmvilla.service.ListingPartnerService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

import java.util.List;

/**
 * Admin management of BFV Listing Partner accounts (created/reset/closed
 * by admin only; a closed account cannot log in until activated).
 * Same ADMIN-only pattern as the other /api/admin controllers; the
 * official Admin page frontend calls these.
 */
@RestController
@RequestMapping("/api/admin/listing-partners")
@PreAuthorize("hasRole('ADMIN')")
public class AdminListingPartnerController {

    private final ListingPartnerService listingPartnerService;
    private ListingPartnerPasswordService passwordService;

    public AdminListingPartnerController(ListingPartnerService listingPartnerService) {
        this.listingPartnerService = listingPartnerService;
    }

    @Autowired(required = false)
    void setPasswordService(ListingPartnerPasswordService passwordService) {
        this.passwordService = passwordService;
    }

    @PostMapping
    public ResponseEntity<ListingPartnerAccountResponse> create(
            @Valid @RequestBody CreateListingPartnerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(listingPartnerService.createAccount(request));
    }

    @GetMapping
    public ResponseEntity<List<ListingPartnerAccountResponse>> list() {
        return ResponseEntity.ok(listingPartnerService.listAccounts());
    }

    /** Sign-ups waiting for approval. */
    @GetMapping("/waiting")
    public ResponseEntity<List<ListingPartnerAccountResponse>> waiting() {
        return ResponseEntity.ok(listingPartnerService.listWaitingAccounts());
    }

    /**
     * Aadhaar card photo. ADMIN-only (class-level), private bytes from
     * the database, never a public URL; no-store so it is not cached.
     */
    @GetMapping("/{id}/aadhaar-image")
    public ResponseEntity<byte[]> aadhaarImage(@PathVariable String id) {
        ListingPartnerService.DecodedImage image = listingPartnerService.aadhaarImage(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .header("Referrer-Policy", "no-referrer")
                .header("Content-Disposition", "inline; filename=\"document\"")
                .body(image.bytes());
    }

    /**
     * Aadhaar card BACK photo. ADMIN-only (class-level), private bytes,
     * never a public URL; no-store so it is not cached.
     */
    @GetMapping("/{id}/aadhaar-back-image")
    public ResponseEntity<byte[]> aadhaarBackImage(@PathVariable String id) {
        ListingPartnerService.DecodedImage image = listingPartnerService.aadhaarBackImage(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .header("Referrer-Policy", "no-referrer")
                .header("Content-Disposition", "inline; filename=\"document\"")
                .body(image.bytes());
    }

    /**
     * Police Verification document photo. ADMIN-only (class-level),
     * private bytes, never a public URL; no-store.
     */
    @GetMapping("/{id}/police-verification-image")
    public ResponseEntity<byte[]> policeVerificationImage(@PathVariable String id) {
        ListingPartnerService.DecodedImage image =
                listingPartnerService.policeVerificationImage(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .header("Referrer-Policy", "no-referrer")
                .header("Content-Disposition", "inline; filename=\"document\"")
                .body(image.bytes());
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<ListingPartnerAccountResponse> approve(@PathVariable String id) {
        return ResponseEntity.ok(listingPartnerService.approveAccount(id));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<ListingPartnerAccountResponse> reject(@PathVariable String id) {
        return ResponseEntity.ok(listingPartnerService.rejectAccount(id));
    }

    @PostMapping("/{id}/reset-password")
    public ResponseEntity<ListingPartnerAccountResponse> resetPassword(
            @PathVariable String id,
            @Valid @RequestBody ResetListingPartnerPasswordRequest request) {
        return ResponseEntity.ok(listingPartnerService.resetPassword(id, request));
    }

    @PostMapping("/{id}/close")
    public ResponseEntity<ListingPartnerAccountResponse> close(@PathVariable String id) {
        return ResponseEntity.ok(listingPartnerService.closeAccount(id));
    }

    @PostMapping("/{id}/activate")
    public ResponseEntity<ListingPartnerAccountResponse> activate(@PathVariable String id) {
        return ResponseEntity.ok(listingPartnerService.activateAccount(id));
    }

    /** Forgot-password requests for manual Aadhaar/document review (default: PENDING). */
    @GetMapping("/password-reset-requests")
    public ResponseEntity<List<PasswordResetRequestResponse>> passwordResetRequests(
            @RequestParam(required = false) PasswordResetRequestStatus status) {
        PasswordResetRequestStatus filter = status == null ? PasswordResetRequestStatus.PENDING : status;
        return ResponseEntity.ok(passwordService.listResetRequests(filter));
    }

    /** Issue a one-time temporary password (expires in 12h, sets mustChangePassword=true). */
    @PostMapping("/password-reset-requests/{id}/issue-temporary-password")
    public ResponseEntity<IssueTemporaryPasswordResponse> issueTemporaryPassword(
            @PathVariable String id,
            Authentication authentication) {
        return ResponseEntity.ok(passwordService.issueTemporaryPassword(id, authentication.getName()));
    }

    /** Reject a PENDING forgot-password request (e.g. documents did not match). */
    @PostMapping("/password-reset-requests/{id}/reject")
    public ResponseEntity<PasswordResetRequestResponse> rejectPasswordResetRequest(
            @PathVariable String id,
            Authentication authentication) {
        return ResponseEntity.ok(passwordService.rejectResetRequest(id, authentication.getName()));
    }
}
