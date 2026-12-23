package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.FlashSaleRequest;
import com.bookfarmvilla.dto.response.FlashSaleResponse;
import com.bookfarmvilla.service.FlashSaleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/flash-sales")
public class FlashSaleController {

    private final FlashSaleService flashSaleService;

    public FlashSaleController(FlashSaleService flashSaleService) {
        this.flashSaleService = flashSaleService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<List<FlashSaleResponse>> list() {
        return ResponseEntity.ok(flashSaleService.findAll());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<FlashSaleResponse> getById(@PathVariable String id) {
        return ResponseEntity.ok(flashSaleService.findById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<FlashSaleResponse> create(@Valid @RequestBody FlashSaleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(flashSaleService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    public ResponseEntity<FlashSaleResponse> update(@PathVariable String id,
                                                     @Valid @RequestBody FlashSaleRequest request) {
        return ResponseEntity.ok(flashSaleService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        flashSaleService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
