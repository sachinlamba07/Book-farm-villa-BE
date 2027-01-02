package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.ChangePasswordRequest;
import com.bookfarmvilla.dto.request.ForgotPasswordRequest;
import com.bookfarmvilla.dto.response.IssueTemporaryPasswordResponse;
import com.bookfarmvilla.dto.response.ListingPartnerProfileResponse;
import com.bookfarmvilla.dto.response.PasswordResetRequestResponse;
import com.bookfarmvilla.entity.ListingPartnerPasswordResetRequest;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.PasswordResetRequestStatus;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.AccountLockedException;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.ListingPartnerPasswordResetRequestRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListingPartnerPasswordServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private ListingPartnerPasswordResetRequestRepository resetRequestRepository;

    @Mock
    private PartnerMoneyService partnerMoneyService;

    private PasswordEncoder passwordEncoder;
    private Clock clock;
    private ListingPartnerPasswordService service;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        clock = Clock.fixed(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.UTC);
        service = new ListingPartnerPasswordService(
                userRepository, resetRequestRepository, passwordEncoder, clock, 12);
        service.setPartnerMoneyService(partnerMoneyService);
    }

    @Test
    void profileReturnsOnlyOwnMappedFieldsWithoutSensitiveData() {
        User partner = approvedPartner("lp-1", "Aman", "aman@example.com", "9876543210", "Secret123!");
        partner.setListingProfilePhoto("img".getBytes(StandardCharsets.UTF_8));
        partner.setListingProfilePhotoContentType("image/jpeg");
        partner.setMustChangePassword(true);
        when(userRepository.findById("lp-1")).thenReturn(Optional.of(partner));
        when(partnerMoneyService.availableForSource(
                "lp-1", com.bookfarmvilla.entity.enums.PayoutSource.LISTING, Instant.now(clock)))
                .thenReturn(new java.math.BigDecimal("200.00"));

        ListingPartnerProfileResponse profile = service.getProfile("lp-1");

        assertEquals("Aman", profile.name());
        assertEquals("9876543210", profile.mobile());
        assertEquals("aman@example.com", profile.email());
        assertEquals("lp-1", profile.partnerId());
        assertEquals("VERIFIED", profile.verificationStatus());
        assertTrue(profile.mustChangePassword());
        assertEquals(0, new java.math.BigDecimal("200.00").compareTo(profile.listingAvailableAmount()));
        assertNotNull(profile.profilePhoto());
        assertTrue(profile.profilePhoto().startsWith("data:image/jpeg;base64,"));
    }

    @Test
    void profileRejectsWaitingOrNonListingPartner() {
        User waiting = approvedPartner("lp-2", "Wait", "w@example.com", "9876543211", "Secret123!");
        waiting.setListingApprovalStatus("WAITING");
        when(userRepository.findById("lp-2")).thenReturn(Optional.of(waiting));
        assertThrows(AccountLockedException.class, () -> service.getProfile("lp-2"));

        User guest = new User();
        guest.setId("g-1");
        guest.setRole(Role.GUEST);
        when(userRepository.findById("g-1")).thenReturn(Optional.of(guest));
        assertThrows(BadRequestException.class, () -> service.getProfile("g-1"));
    }

    @Test
    void changePasswordFailsOnWrongCurrentOrShortOrSamePassword() {
        User partner = approvedPartner("lp-1", "Aman", "aman@example.com", "9876543210", "OldPass123");
        when(userRepository.findById("lp-1")).thenReturn(Optional.of(partner));

        BadRequestException wrong = assertThrows(BadRequestException.class,
                () -> service.changePassword("lp-1", new ChangePasswordRequest("WrongPass1", "NewPass123")));
        assertEquals("Current password is incorrect.", wrong.getMessage());

        assertThrows(BadRequestException.class,
                () -> service.changePassword("lp-1", new ChangePasswordRequest("OldPass123", "short1")));

        assertThrows(BadRequestException.class,
                () -> service.changePassword("lp-1", new ChangePasswordRequest("OldPass123", "OldPass123")));
        verify(userRepository, never()).save(any());
    }

    @Test
    void changePasswordSucceedsAndClearsMustChangePasswordAndTempMetadata() {
        User partner = approvedPartner("lp-1", "Aman", "aman@example.com", "9876543210", "TempPass12");
        partner.setMustChangePassword(true);
        partner.setTempPasswordIssuedAt(Instant.now(clock));
        partner.setTempPasswordExpiresAt(Instant.now(clock).plus(Duration.ofHours(12)));
        partner.setTempPasswordIssuedByUserId("admin-1");
        partner.setFailedLoginAttempts(3);
        when(userRepository.findById("lp-1")).thenReturn(Optional.of(partner));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result = service.changePassword(
                "lp-1", new ChangePasswordRequest("TempPass12", "BrandNewPass99"));

        assertEquals(false, result.get("mustChangePassword"));
        assertNotNull(result.get("message"));
        assertFalse(partner.isMustChangePassword());
        assertNull(partner.getTempPasswordExpiresAt());
        assertNull(partner.getTempPasswordIssuedAt());
        assertNull(partner.getTempPasswordIssuedByUserId());
        assertEquals(0, partner.getFailedLoginAttempts());
        assertTrue(passwordEncoder.matches("BrandNewPass99", partner.getPasswordHash()));
    }

    @Test
    void forgotPasswordReturnsSameGenericMessageForUnknownOrMismatchedAccount() {
        when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());
        Map<String, String> r1 = service.submitForgotPassword(
                new ForgotPasswordRequest("unknown@example.com", "9876543210"));
        assertEquals(ListingPartnerPasswordService.GENERIC_FORGOT_MESSAGE, r1.get("message"));

        User partner = approvedPartner("lp-1", "Aman", "aman@example.com", "9876543210", "Pass12345");
        when(userRepository.findByEmail("aman@example.com")).thenReturn(Optional.of(partner));
        Map<String, String> r2 = service.submitForgotPassword(
                new ForgotPasswordRequest("aman@example.com", "9999999999"));
        assertEquals(ListingPartnerPasswordService.GENERIC_FORGOT_MESSAGE, r2.get("message"));

        verify(resetRequestRepository, never()).save(any());
    }

    @Test
    void forgotPasswordCreatesPendingOnceAndDeduplicatesDuplicateRequests() {
        User partner = approvedPartner("lp-1", "Aman", "aman@example.com", "9876543210", "Pass12345");
        when(userRepository.findByEmail("aman@example.com")).thenReturn(Optional.of(partner));
        when(resetRequestRepository.findByUser_IdAndStatus("lp-1", PasswordResetRequestStatus.PENDING))
                .thenReturn(Optional.empty());

        Map<String, String> r1 = service.submitForgotPassword(
                new ForgotPasswordRequest(" Aman@Example.com ", "+91 9876543210"));
        assertEquals(ListingPartnerPasswordService.GENERIC_FORGOT_MESSAGE, r1.get("message"));

        ArgumentCaptor<ListingPartnerPasswordResetRequest> captor =
                ArgumentCaptor.forClass(ListingPartnerPasswordResetRequest.class);
        verify(resetRequestRepository).save(captor.capture());
        assertEquals(PasswordResetRequestStatus.PENDING, captor.getValue().getStatus());
        assertEquals("9876543210", captor.getValue().getMobile());

        when(resetRequestRepository.findByUser_IdAndStatus("lp-1", PasswordResetRequestStatus.PENDING))
                .thenReturn(Optional.of(captor.getValue()));
        service.submitForgotPassword(new ForgotPasswordRequest("aman@example.com", "9876543210"));
        verify(resetRequestRepository).save(any()); // still saved only once
    }

    @Test
    void adminIssueTemporaryPasswordHashesWithExpiryAndAuditTrail() {
        User partner = approvedPartner("lp-1", "Aman", "aman@example.com", "9876543210", "OldPass123");
        User admin = new User();
        admin.setId("admin-1");
        admin.setName("Admin User");
        admin.setRole(Role.ADMIN);

        ListingPartnerPasswordResetRequest req = new ListingPartnerPasswordResetRequest();
        req.setId("req-1");
        req.setUser(partner);
        req.setEmail(partner.getEmail());
        req.setMobile(partner.getPhone());
        req.setStatus(PasswordResetRequestStatus.PENDING);
        req.setRequestedAt(Instant.now(clock));

        when(resetRequestRepository.findByIdForUpdate("req-1")).thenReturn(Optional.of(req));
        when(userRepository.findById("admin-1")).thenReturn(Optional.of(admin));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(resetRequestRepository.save(any(ListingPartnerPasswordResetRequest.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        IssueTemporaryPasswordResponse res = service.issueTemporaryPassword("req-1", "admin-1");

        assertNotNull(res.temporaryPassword());
        assertTrue(res.temporaryPassword().length() >= 8);
        assertTrue(res.mustChangePassword());
        assertEquals(Instant.now(clock).plus(Duration.ofHours(12)), res.expiresAt());
        assertEquals("admin-1", res.issuedByUserId());
        assertTrue(partner.isMustChangePassword());
        assertEquals("admin-1", partner.getTempPasswordIssuedByUserId());
        assertTrue(passwordEncoder.matches(res.temporaryPassword(), partner.getPasswordHash()));
        assertEquals(PasswordResetRequestStatus.ISSUED, req.getStatus());
        assertEquals(admin, req.getProcessedByUser());
    }

    @Test
    void adminRejectMarksRequestRejected() {
        User partner = approvedPartner("lp-1", "Aman", "aman@example.com", "9876543210", "OldPass123");
        User admin = new User();
        admin.setId("admin-1");
        admin.setName("Admin");
        ListingPartnerPasswordResetRequest req = new ListingPartnerPasswordResetRequest();
        req.setId("req-1");
        req.setUser(partner);
        req.setStatus(PasswordResetRequestStatus.PENDING);
        when(resetRequestRepository.findByIdForUpdate("req-1")).thenReturn(Optional.of(req));
        when(userRepository.findById("admin-1")).thenReturn(Optional.of(admin));
        when(resetRequestRepository.save(any(ListingPartnerPasswordResetRequest.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        PasswordResetRequestResponse res = service.rejectResetRequest("req-1", "admin-1");

        assertEquals(PasswordResetRequestStatus.REJECTED, res.status());
        assertEquals("admin-1", res.processedByUserId());
    }

    @Test
    void rateLimiterBlocksAfterFiveRequestsPerWindow() {
        ForgotPasswordRateLimiter limiter = new ForgotPasswordRateLimiter(clock);
        for (int i = 0; i < ForgotPasswordRateLimiter.MAX_REQUESTS; i++) {
            assertTrue(limiter.allow("203.0.113.10"));
        }
        assertFalse(limiter.allow("203.0.113.10"));
        assertTrue(limiter.allow("203.0.113.11")); // distinct IP still allowed
    }

    private User approvedPartner(String id, String name, String email, String phone, String rawPass) {
        User u = new User();
        u.setId(id);
        u.setName(name);
        u.setEmail(email);
        u.setPhone(phone);
        u.setRole(Role.LISTING_PARTNER);
        u.setListingApprovalStatus("APPROVED");
        u.setAccountClosed(false);
        u.setPasswordHash(passwordEncoder.encode(rawPass));
        return u;
    }
}
