package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.response.BookedDatesResponse;
import com.bookfarmvilla.dto.response.CalendarPricesResponse;
import com.bookfarmvilla.service.PeakPricingService;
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
 * Public booked-date calendar and per-night peak pricing calendar for one
 * property. Lives under /api/properties/**, which SecurityConfig already
 * permits for GET, so no security change was needed.
 */
@RestController
@RequestMapping("/api/properties")
public class PropertyAvailabilityController {

    private final PropertyAvailabilityService availabilityService;
    private final PeakPricingService peakPricingService;

    public PropertyAvailabilityController(
            PropertyAvailabilityService availabilityService,
            PeakPricingService peakPricingService
    ) {
        this.availabilityService = availabilityService;
        this.peakPricingService = peakPricingService;
    }

    @GetMapping("/{id}/booked-dates")
    public ResponseEntity<BookedDatesResponse> bookedDates(
            @PathVariable String id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(availabilityService.bookedDates(id, from, to));
    }

    @GetMapping("/{id}/calendar-prices")
    public ResponseEntity<CalendarPricesResponse> calendarPrices(
            @PathVariable String id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String month) {
        return ResponseEntity.ok(peakPricingService.calendarPrices(id, from, to, month));
    }
}
