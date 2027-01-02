package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.ReservationQuoteRequest;
import com.bookfarmvilla.dto.request.ReservationRequest;
import com.bookfarmvilla.dto.response.ReservationQuoteResponse;
import com.bookfarmvilla.dto.response.ReservationResponse;
import com.bookfarmvilla.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @PostMapping("/quote")
    public ResponseEntity<ReservationQuoteResponse> quote(
            @Valid @RequestBody ReservationQuoteRequest request
    ) {
        return ResponseEntity.ok(reservationService.quote(
                request.propertyId(),
                request.checkInDate(),
                request.checkOutDate(),
                request.guests(),
                request.couponCode(),
                request.customerPhone(),
                request.customerEmail()
        ));
    }

    @PostMapping
    public ResponseEntity<ReservationResponse> submit(
            @Valid @RequestBody ReservationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reservationService.submit(request));
    }
}
