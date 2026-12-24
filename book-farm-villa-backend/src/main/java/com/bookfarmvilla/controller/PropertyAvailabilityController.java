package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.response.BookedDatesResponse;
import com.bookfarmvilla.service.PropertyAvailabilityService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Public booked-date calendar for one property, used by the app (and usable
 * by the website) to block already-booked dates. Lives under
 * /api/properties/**, which SecurityConfig already permits for GET, so no
 * security change was needed. Returns dates only - no customer data.
 */
@RestController
@RequestMapping("/api/properties")
public class PropertyAvailabilityController {

    private final PropertyAvailabilityService availabilityService;

    public PropertyAvailabilityController(PropertyAvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    @GetMapping("/{id}/booked-dates")
    public ResponseEntity<BookedDatesResponse> bookedDates(
            @PathVariable String id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(availabilityService.bookedDates(id, from, to));
    }
}
