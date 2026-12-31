package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.CreateListingPartnerRequest;
import com.bookfarmvilla.dto.request.ForgotPasswordRequest;
import com.bookfarmvilla.dto.request.LoginRequest;
import com.bookfarmvilla.dto.request.RegisterRequest;
import com.bookfarmvilla.dto.request.RegisterStaffRequest;
import com.bookfarmvilla.dto.response.AuthResponse;
import com.bookfarmvilla.dto.response.ListingPartnerAccountResponse;
import com.bookfarmvilla.service.AuthService;
import com.bookfarmvilla.service.ForgotPasswordRateLimiter;
import com.bookfarmvilla.service.ListingPartnerPasswordService;
import com.bookfarmvilla.service.ListingPartnerService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AuthService authService;
    private final ListingPartnerService listingPartnerService;
    private final boolean publicRegistrationEnabled;
    private ListingPartnerPasswordService passwordService;
    private ForgotPasswordRateLimiter forgotPasswordRateLimiter;

    public AuthController(
            AuthService authService,
            ListingPartnerService listingPartnerService,
            @Value("${app.auth.public-registration-enabled:false}") boolean publicRegistrationEnabled) {
        this.authService = authService;
        this.listingPartnerService = listingPartnerService;
        this.publicRegistrationEnabled = publicRegistrationEnabled;
    }

    @Autowired(required = false)
    void setPasswordResetServices(ListingPartnerPasswordService passwordService,
                                  ForgotPasswordRateLimiter forgotPasswordRateLimiter) {
        this.passwordService = passwordService;
        this.forgotPasswordRateLimiter = forgotPasswordRateLimiter;
    }

    /**
     * Public self-registration (GUEST role). Disabled by default because guests
     * have
     * no features yet, and open sign-up only creates accounts that could probe the
     * API.
     */
    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        if (!publicRegistrationEnabled) {
            throw new AccessDeniedException("Public registration is disabled");
        }
        AuthResponse response = authService.register(request);
        log.info("POST /api/auth/register - registered userId={}", response.userId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** ADMIN-only: create a STAFF or ADMIN account for the internal team. */
    @PostMapping("/register-staff")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AuthResponse> registerStaff(@Valid @RequestBody RegisterStaffRequest request) {
        AuthResponse response = authService.registerStaff(request);
        log.info("POST /api/auth/register-staff - created userId={}, role={}", response.userId(), response.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Public BFV Listing Partner sign-up. Account stays WAITING and
     * login opens only after admin approval. No token is returned.
     */
    @PostMapping("/listing-partner/signup")
    public ResponseEntity<ListingPartnerAccountResponse> listingPartnerSignUp(
            @Valid @RequestBody CreateListingPartnerRequest request) {
        ListingPartnerAccountResponse response = listingPartnerService.signUp(request);
        log.info("POST /api/auth/listing-partner/signup - waiting userId={}", response.id());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Public forgot-password request for BFV Listing Partner (no paid OTP/SMS/link).
     * Rate-limited per IP. Always returns the same generic success message whether
     * or not an account matches.
     */
    @PostMapping("/listing-partner/forgot-password")
    public ResponseEntity<Map<String, String>> listingPartnerForgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest) {
        String ip = extractClientIp(httpRequest);
        if (forgotPasswordRateLimiter != null && !forgotPasswordRateLimiter.allow(ip)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message", "Too many requests. Please try again later."));
        }
        return ResponseEntity.ok(passwordService.submitForgotPassword(request));
    }

    private String extractClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        log.info("POST /api/auth/login - login successful userId={}, role={}", response.userId(), response.role());
        return ResponseEntity.ok(response);
    }
}