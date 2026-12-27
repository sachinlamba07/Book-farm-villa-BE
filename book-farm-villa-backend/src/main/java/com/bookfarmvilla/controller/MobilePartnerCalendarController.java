package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.PartnerBlockDateRequest;
import com.bookfarmvilla.dto.response.PartnerBlockedDatesResponse;
import com.bookfarmvilla.service.PartnerCalendarService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Partner Mode calendar block/open for the partner's own property.
 * Same base path and login rule as MobilePartnerController; the service
 * scopes every call to the logged-in partner's own property.
 */
@RestController
@RequestMapping("/api/mobile/partner/properties/{id}/blocked-dates")
@PreAuthorize("isAuthenticated()")
public class MobilePartnerCalendarController {

    private final PartnerCalendarService partnerCalendarService;

    public MobilePartnerCalendarController(PartnerCalendarService partnerCalendarService) {
        this.partnerCalendarService = partnerCalendarService;
    }

    @GetMapping
    public ResponseEntity<PartnerBlockedDatesResponse> listBlockedDates(
            Authentication authentication, @PathVariable String id) {
        return ResponseEntity.ok(
                partnerCalendarService.listBlockedDates(authentication.getName(), id));
    }

    @PostMapping
    public ResponseEntity<PartnerBlockedDatesResponse> blockDate(
            Authentication authentication, @PathVariable String id,
            @Valid @RequestBody PartnerBlockDateRequest request) {
        return ResponseEntity.ok(
                partnerCalendarService.blockDate(authentication.getName(), id, request.date()));
    }

    @DeleteMapping("/{date}")
    public ResponseEntity<PartnerBlockedDatesResponse> openDate(
            Authentication authentication, @PathVariable String id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(
                partnerCalendarService.openDate(authentication.getName(), id, date));
    }
}
