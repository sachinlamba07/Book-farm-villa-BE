package com.bookfarmvilla.service;

import com.bookfarmvilla.config.JwtUtil;
import com.bookfarmvilla.dto.request.MobileOtpRequest;
import com.bookfarmvilla.dto.request.MobileOtpVerifyRequest;
import com.bookfarmvilla.dto.response.AuthResponse;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MobileAuthServiceTest {

    private static final String PHONE = "9876543210";

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtUtil jwtUtil;

    private MobileAuthService service;
    private MutableClock clock;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-24T10:00:00Z"));
        service = new MobileAuthService(userRepository, passwordEncoder, jwtUtil, "1234", clock);
    }

    @Test
    void requestOtpAcceptsValidPhoneAndRejectsInvalid() {
        assertEquals(300, service.requestOtp(new MobileOtpRequest(PHONE)).expiresInSeconds());
        assertThrows(BadRequestException.class,
                () -> service.requestOtp(new MobileOtpRequest("12345")));
    }

    @Test
    void verifyWithWrongOtpFails() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        assertThrows(BadCredentialsException.class,
                () -> service.verifyOtp(new MobileOtpVerifyRequest(PHONE, "9999", null, null)));
    }

    @Test
    void verifyAfterExpiryFails() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        clock.advanceSeconds(301);
        assertThrows(BadCredentialsException.class,
                () -> service.verifyOtp(new MobileOtpVerifyRequest(PHONE, "1234", null, null)));
    }

    @Test
    void verifyCreatesUserOnSignupForNewPhone() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.empty());
        when(passwordEncoder.encode(any())).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId("new-user-id");
            return user;
        });
        when(jwtUtil.generateToken(eq("new-user-id"), eq(PHONE + "@mobile.bookfarmvilla.local"), eq("GUEST")))
                .thenReturn("token");

        AuthResponse response = service.verifyOtp(new MobileOtpVerifyRequest(
                PHONE, "1234", "Nitin", LocalDate.of(2000, 1, 1)));

        assertEquals("token", response.token());
        assertEquals(Role.GUEST, response.role());
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals(PHONE, captor.getValue().getPhone());
        assertEquals("Nitin", captor.getValue().getName());
    }

    @Test
    void verifyReturnsExistingUserWithoutCreatingNew() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        User existing = new User();
        existing.setId("existing-id");
        existing.setName("Existing");
        existing.setEmail("existing@example.com");
        existing.setPhone(PHONE);
        existing.setRole(Role.GUEST);
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.of(existing));
        when(jwtUtil.generateToken("existing-id", "existing@example.com", "GUEST")).thenReturn("token");

        AuthResponse response = service.verifyOtp(
                new MobileOtpVerifyRequest(PHONE, "1234", null, null));

        assertEquals("existing-id", response.userId());
    }

    @Test
    void verifySucceedsForWaitingListingPartnerMobile() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        User waiting = new User();
        waiting.setId("listing-id");
        waiting.setName("Lister");
        waiting.setEmail("lister@example.com");
        waiting.setPhone(PHONE);
        waiting.setRole(Role.LISTING_PARTNER);
        waiting.setListingApprovalStatus("WAITING");
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.of(waiting));
        when(jwtUtil.generateToken("listing-id", "lister@example.com", "LISTING_PARTNER"))
                .thenReturn("token");

        AuthResponse response = service.verifyOtp(
                new MobileOtpVerifyRequest(PHONE, "1234", null, null));

        assertEquals("token", response.token());
        assertEquals("listing-id", response.userId());
    }

    @Test
    void verifySucceedsForRejectedListingPartnerMobileAndFillsPlaceholderName() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        User rejected = new User();
        rejected.setId("listing-id");
        rejected.setName("Property Owner");
        rejected.setEmail("lister@example.com");
        rejected.setPhone(PHONE);
        rejected.setRole(Role.LISTING_PARTNER);
        rejected.setListingApprovalStatus("REJECTED");
        rejected.setAccountClosed(true);
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.of(rejected));
        when(jwtUtil.generateToken("listing-id", "lister@example.com", "LISTING_PARTNER"))
                .thenReturn("token");

        AuthResponse response = service.verifyOtp(
                new MobileOtpVerifyRequest(PHONE, "1234", "Real Name", null));

        assertEquals("token", response.token());
        assertEquals("Real Name", response.name());
    }

    @Test
    void under18SignupIsRejected() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.empty());
        assertThrows(BadRequestException.class, () -> service.verifyOtp(
                new MobileOtpVerifyRequest(PHONE, "1234", "Kid", LocalDate.of(2020, 1, 1))));
    }

    @Test
    void loginWithUnregisteredNumberIsRejectedAndCreatesNothing() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.empty());
        BadRequestException error = assertThrows(BadRequestException.class,
                () -> service.verifyOtp(new MobileOtpVerifyRequest(PHONE, "1234", null, null)));
        assertEquals("This number is not registered. Please Sign Up first.", error.getMessage());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void signupWithoutNameOrDateOfBirthIsRejected() {
        service.requestOtp(new MobileOtpRequest(PHONE));
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.empty());
        assertThrows(BadRequestException.class, () -> service.verifyOtp(
                new MobileOtpVerifyRequest(PHONE, "1234", "Nitin", null)));
        service.requestOtp(new MobileOtpRequest(PHONE));
        assertThrows(BadRequestException.class, () -> service.verifyOtp(
                new MobileOtpVerifyRequest(PHONE, "1234", null, LocalDate.of(2000, 1, 1))));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void oldGuestPlaceholderCannotLoginButSignupRegistersIt() {
        User guest = new User();
        guest.setId("guest-id");
        guest.setName("Guest");
        guest.setEmail(PHONE + "@mobile.bookfarmvilla.local");
        guest.setPhone(PHONE);
        guest.setRole(Role.GUEST);
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.of(guest));

        service.requestOtp(new MobileOtpRequest(PHONE));
        assertThrows(BadRequestException.class,
                () -> service.verifyOtp(new MobileOtpVerifyRequest(PHONE, "1234", null, null)));

        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtUtil.generateToken("guest-id", PHONE + "@mobile.bookfarmvilla.local", "GUEST"))
                .thenReturn("token");
        service.requestOtp(new MobileOtpRequest(PHONE));
        AuthResponse response = service.verifyOtp(new MobileOtpVerifyRequest(
                PHONE, "1234", "Nitin", LocalDate.of(2000, 1, 1)));
        assertEquals("Nitin", response.name());
    }

    @Test
    void checkUserReportsRegisteredOnlyForNamedAccounts() {
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.empty());
        assertFalse(service.checkUser(new MobileOtpRequest(PHONE)).registered());

        User guest = new User();
        guest.setName("Guest");
        guest.setPhone(PHONE);
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.of(guest));
        assertFalse(service.checkUser(new MobileOtpRequest(PHONE)).registered());

        User owner = new User();
        owner.setName("Property Owner");
        owner.setPhone(PHONE);
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.of(owner));
        assertTrue(service.checkUser(new MobileOtpRequest(PHONE)).registered());

        User customer = new User();
        customer.setName("Nitin");
        customer.setPhone(PHONE);
        when(userRepository.findByPhone(PHONE)).thenReturn(Optional.of(customer));
        assertTrue(service.checkUser(new MobileOtpRequest(PHONE)).registered());
    }

    private static class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advanceSeconds(long seconds) {
            instant = instant.plusSeconds(seconds);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
