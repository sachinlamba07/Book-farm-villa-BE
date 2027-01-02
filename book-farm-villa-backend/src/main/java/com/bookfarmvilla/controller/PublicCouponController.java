package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.PublicCouponValidateRequest;
import com.bookfarmvilla.dto.response.PublicCouponValidateResponse;
import com.bookfarmvilla.service.PromoPartnerService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public website coupon validation endpoint.
 * Never returns creator earning percent or creator contact details.
 */
@RestController
@RequestMapping("/api/public/coupons")
public class PublicCouponController {

    private final PromoPartnerService promoPartnerService;

    public PublicCouponController(PromoPartnerService promoPartnerService) {
        this.promoPartnerService = promoPartnerService;
    }

    @PostMapping("/validate")
    public ResponseEntity<PublicCouponValidateResponse> validate(
            @Valid @RequestBody PublicCouponValidateRequest request) {
        return ResponseEntity.ok(promoPartnerService.validatePublicCoupon(request));
    }
}
