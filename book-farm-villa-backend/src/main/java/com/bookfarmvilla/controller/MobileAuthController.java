package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.MobileOtpRequest;
import com.bookfarmvilla.dto.request.MobileOtpVerifyRequest;
import com.bookfarmvilla.dto.response.AuthResponse;
import com.bookfarmvilla.dto.response.MobileCheckUserResponse;
import com.bookfarmvilla.dto.response.MobileOtpResponse;
import com.bookfarmvilla.service.MobileAuthService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Mobile app OTP login. Website auth (/api/auth/**) is unchanged. */
@RestController
@RequestMapping("/api/mobile/auth")
public class MobileAuthController {

    private static final Logger log = LoggerFactory.getLogger(MobileAuthController.class);

    private final MobileAuthService mobileAuthService;

    public MobileAuthController(MobileAuthService mobileAuthService) {
        this.mobileAuthService = mobileAuthService;
    }

    @PostMapping("/check-user")
    public ResponseEntity<MobileCheckUserResponse> checkUser(@Valid @RequestBody MobileOtpRequest request) {
        return ResponseEntity.ok(mobileAuthService.checkUser(request));
    }

    @PostMapping("/otp/request")
    public ResponseEntity<MobileOtpResponse> requestOtp(@Valid @RequestBody MobileOtpRequest request) {
        log.info("POST /api/mobile/auth/otp/request");
        return ResponseEntity.ok(mobileAuthService.requestOtp(request));
    }

    @PostMapping("/otp/verify")
    public ResponseEntity<AuthResponse> verifyOtp(@Valid @RequestBody MobileOtpVerifyRequest request) {
        AuthResponse response = mobileAuthService.verifyOtp(request);
        log.info("POST /api/mobile/auth/otp/verify - login successful userId={}, role={}",
                response.userId(), response.role());
        return ResponseEntity.ok(response);
    }
}
