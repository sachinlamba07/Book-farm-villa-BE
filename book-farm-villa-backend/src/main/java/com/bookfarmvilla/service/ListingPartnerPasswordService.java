package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.ChangePasswordRequest;
import com.bookfarmvilla.dto.request.ForgotPasswordRequest;
import com.bookfarmvilla.dto.response.IssueTemporaryPasswordResponse;
import com.bookfarmvilla.dto.response.ListingPartnerProfileResponse;
import com.bookfarmvilla.dto.response.PasswordResetRequestResponse;
import com.bookfarmvilla.entity.ListingPartnerPasswordResetRequest;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.PasswordResetRequestStatus;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.AccountLockedException;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.ListingPartnerPasswordResetRequestRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * BFV Listing Partner profile, in-app password change, and document-verified
 * forgot-password workflow (no paid OTP / SMS / email link).
 * Plaintext passwords are NEVER stored or logged anywhere.
 */
@Service
public class ListingPartnerPasswordService {

    private static final Logger log = LoggerFactory.getLogger(ListingPartnerPasswordService.class);

    public static final String GENERIC_FORGOT_MESSAGE =
            "Request received. Our team will contact you after matching your documents.";

    public static final int MIN_PASSWORD_LENGTH = 8;
    private static final int TEMP_PASSWORD_LENGTH = 12;
    // Unambiguous alphanumeric + safe symbols for easy verbal/chat sharing by Admin.
    private static final String TEMP_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String TEMP_LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String TEMP_DIGITS = "23456789";
    private static final String TEMP_ALL = TEMP_UPPER + TEMP_LOWER + TEMP_DIGITS;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final ListingPartnerPasswordResetRequestRepository resetRequestRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final Duration tempPasswordTtl;
    private PartnerMoneyService partnerMoneyService;

    @Autowired(required = false)
    void setPartnerMoneyService(PartnerMoneyService partnerMoneyService) {
        this.partnerMoneyService = partnerMoneyService;
    }

    public ListingPartnerPasswordService(
            UserRepository userRepository,
            ListingPartnerPasswordResetRequestRepository resetRequestRepository,
            PasswordEncoder passwordEncoder,
            Clock clock,
            @Value("${app.listing-partner.temp-password-expiry-hours:12}") long expiryHours) {
        this.userRepository = userRepository;
        this.resetRequestRepository = resetRequestRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.tempPasswordTtl = Duration.ofHours(Math.max(1, expiryHours));
    }

    // ---- 1) Listing Partner Profile ----

    @Transactional(readOnly = true)
    public ListingPartnerProfileResponse getProfile(String userId) {
        User user = requireActiveListingPartner(userId);
        BigDecimal listingAvailable = partnerMoneyService != null
                ? partnerMoneyService.availableForSource(userId, PayoutSource.LISTING, Instant.now(clock))
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return new ListingPartnerProfileResponse(
                user.getName(),
                user.getPhone(),
                user.getEmail(),
                ListingPartnerService.profilePhotoDataUri(user),
                user.getId(),
                mapVerificationStatus(user.getListingApprovalStatus()),
                user.isMustChangePassword(),
                listingAvailable);
    }

    static String mapVerificationStatus(String dbStatus) {
        if ("APPROVED".equalsIgnoreCase(dbStatus)) {
            return "VERIFIED";
        }
        if ("WAITING".equalsIgnoreCase(dbStatus)) {
            return "PENDING";
        }
        if ("REJECTED".equalsIgnoreCase(dbStatus)) {
            return "REJECTED";
        }
        return dbStatus == null ? "PENDING" : dbStatus;
    }

    // ---- 2) Change Password ----

    @Transactional
    public Map<String, Object> changePassword(String userId, ChangePasswordRequest request) {
        User user = requireActiveListingPartner(userId);
        String current = request.currentPassword();
        String next = request.newPassword();

        if (!passwordEncoder.matches(current, user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect.");
        }
        if (next == null || next.length() < MIN_PASSWORD_LENGTH) {
            throw new BadRequestException("New password must be at least 8 characters long.");
        }
        if (next.equals(current) || passwordEncoder.matches(next, user.getPasswordHash())) {
            throw new BadRequestException("New password must be different from your current password.");
        }

        user.setPasswordHash(passwordEncoder.encode(next));
        user.setMustChangePassword(false);
        user.setTempPasswordExpiresAt(null);
        user.setTempPasswordIssuedAt(null);
        user.setTempPasswordIssuedByUserId(null);
        user.setFailedLoginAttempts(0);
        userRepository.save(user);

        log.info("Listing partner changed password userId={}", user.getId());
        return Map.of(
                "message", "Password changed successfully.",
                "mustChangePassword", false);
    }

    // ---- 3) Forgot Password (public, no paid OTP/link) ----

    /**
     * Always returns the exact same generic message whether or not an account
     * matches, so attackers cannot enumerate registered emails/mobiles.
     * Deduplicates PENDING requests per account.
     */
    @Transactional
    public Map<String, String> submitForgotPassword(ForgotPasswordRequest request) {
        String email = request.email() == null ? "" : request.email().trim().toLowerCase();
        String mobile = MobileAuthService.normalizePhoneSafe(request.mobile());

        if (!email.isEmpty() && mobile != null) {
            userRepository.findByEmail(email)
                    .filter(user -> user.getRole() == Role.LISTING_PARTNER)
                    .filter(user -> !user.isAccountClosed())
                    .filter(user -> mobile.equals(MobileAuthService.normalizePhoneSafe(user.getPhone())))
                    .ifPresent(user -> createPendingIfAbsent(user, email, mobile));
        }

        return Map.of("message", GENERIC_FORGOT_MESSAGE);
    }

    private void createPendingIfAbsent(User user, String email, String mobile) {
        boolean alreadyPending = resetRequestRepository
                .findByUser_IdAndStatus(user.getId(), PasswordResetRequestStatus.PENDING)
                .isPresent();
        if (alreadyPending) {
            return;
        }
        ListingPartnerPasswordResetRequest resetRequest = new ListingPartnerPasswordResetRequest();
        resetRequest.setUser(user);
        resetRequest.setEmail(email);
        resetRequest.setMobile(mobile);
        resetRequest.setStatus(PasswordResetRequestStatus.PENDING);
        resetRequest.setRequestedAt(Instant.now(clock));
        resetRequestRepository.save(resetRequest);
        log.info("Created forgot-password request userId={}", user.getId());
    }

    // ---- Admin: Forgot Password review & temporary password issuance ----

    @Transactional(readOnly = true)
    public List<PasswordResetRequestResponse> listResetRequests(PasswordResetRequestStatus status) {
        List<ListingPartnerPasswordResetRequest> rows = status != null
                ? resetRequestRepository.findByStatusWithUsers(status)
                : resetRequestRepository.findAllWithUsers();
        return rows.stream().map(this::toResponse).toList();
    }

    @Transactional
    public IssueTemporaryPasswordResponse issueTemporaryPassword(String requestId, String adminUserId) {
        ListingPartnerPasswordResetRequest resetRequest = resetRequestRepository
                .findByIdForUpdate(requestId)
                .orElseThrow(() -> ResourceNotFoundException.of("Password reset request", requestId));
        if (resetRequest.getStatus() != PasswordResetRequestStatus.PENDING) {
            throw new BadRequestException(
                    "Only a PENDING request can be issued; this request is already " + resetRequest.getStatus());
        }
        User admin = userRepository.findById(adminUserId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        User partner = resetRequest.getUser();
        if (partner.getRole() != Role.LISTING_PARTNER) {
            throw new BadRequestException("Account is not a listing partner account.");
        }

        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(tempPasswordTtl);
        String tempPassword = generateTemporaryPassword();

        partner.setPasswordHash(passwordEncoder.encode(tempPassword));
        partner.setMustChangePassword(true);
        partner.setTempPasswordIssuedAt(now);
        partner.setTempPasswordExpiresAt(expiresAt);
        partner.setTempPasswordIssuedByUserId(admin.getId());
        partner.setFailedLoginAttempts(0);
        userRepository.save(partner);

        resetRequest.setStatus(PasswordResetRequestStatus.ISSUED);
        resetRequest.setProcessedAt(now);
        resetRequest.setProcessedByUser(admin);
        resetRequest.setTempPasswordExpiresAt(expiresAt);
        resetRequestRepository.save(resetRequest);

        // NEVER log tempPassword!
        log.info("Issued temporary password requestId={} partnerUserId={} adminUserId={} expiresAt={}",
                resetRequest.getId(), partner.getId(), admin.getId(), expiresAt);

        return new IssueTemporaryPasswordResponse(
                resetRequest.getId(),
                partner.getId(),
                partner.getName(),
                partner.getEmail(),
                partner.getPhone(),
                tempPassword,
                expiresAt,
                true,
                admin.getId(),
                admin.getName());
    }

    @Transactional
    public PasswordResetRequestResponse rejectResetRequest(String requestId, String adminUserId) {
        ListingPartnerPasswordResetRequest resetRequest = resetRequestRepository
                .findByIdForUpdate(requestId)
                .orElseThrow(() -> ResourceNotFoundException.of("Password reset request", requestId));
        if (resetRequest.getStatus() != PasswordResetRequestStatus.PENDING) {
            throw new BadRequestException(
                    "Only a PENDING request can be rejected; this request is already " + resetRequest.getStatus());
        }
        User admin = userRepository.findById(adminUserId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));

        resetRequest.setStatus(PasswordResetRequestStatus.REJECTED);
        resetRequest.setProcessedAt(Instant.now(clock));
        resetRequest.setProcessedByUser(admin);
        return toResponse(resetRequestRepository.save(resetRequest));
    }

    static String generateTemporaryPassword() {
        char[] buf = new char[TEMP_PASSWORD_LENGTH];
        buf[0] = TEMP_UPPER.charAt(RANDOM.nextInt(TEMP_UPPER.length()));
        buf[1] = TEMP_LOWER.charAt(RANDOM.nextInt(TEMP_LOWER.length()));
        buf[2] = TEMP_DIGITS.charAt(RANDOM.nextInt(TEMP_DIGITS.length()));
        for (int i = 3; i < TEMP_PASSWORD_LENGTH; i++) {
            buf[i] = TEMP_ALL.charAt(RANDOM.nextInt(TEMP_ALL.length()));
        }
        // Fisher-Yates shuffle
        for (int i = buf.length - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char tmp = buf[i];
            buf[i] = buf[j];
            buf[j] = tmp;
        }
        return new String(buf);
    }

    private User requireActiveListingPartner(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        if (user.getRole() != Role.LISTING_PARTNER) {
            throw new BadRequestException("This account is not a listing partner account");
        }
        if (user.isAccountClosed()) {
            throw new AccountLockedException(
                    "This account is closed. Please contact BookFarmVilla support.");
        }
        if (!"APPROVED".equals(user.getListingApprovalStatus())) {
            throw new AccountLockedException("REJECTED".equals(user.getListingApprovalStatus())
                    ? "Your account was not approved. Please contact BookFarmVilla support."
                    : "Your account is waiting for approval. Please wait for the BookFarmVilla team to approve it.");
        }
        return user;
    }

    private PasswordResetRequestResponse toResponse(ListingPartnerPasswordResetRequest r) {
        User partner = r.getUser();
        User admin = r.getProcessedByUser();
        return new PasswordResetRequestResponse(
                r.getId(),
                partner != null ? partner.getId() : null,
                partner != null ? partner.getName() : null,
                r.getEmail(),
                r.getMobile(),
                r.getStatus(),
                r.getRequestedAt(),
                r.getProcessedAt(),
                admin != null ? admin.getId() : null,
                admin != null ? admin.getName() : null,
                r.getTempPasswordExpiresAt());
    }
}
