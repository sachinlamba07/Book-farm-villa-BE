package com.bookfarmvilla.service;

import com.bookfarmvilla.config.JwtUtil;
import com.bookfarmvilla.dto.request.MobileOtpRequest;
import com.bookfarmvilla.dto.request.MobileOtpVerifyRequest;
import com.bookfarmvilla.dto.response.AuthResponse;
import com.bookfarmvilla.dto.response.MobileCheckUserResponse;
import com.bookfarmvilla.dto.response.MobileOtpResponse;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.AccountLockedException;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mobile OTP login for the app, reusing the existing users table and JWT.
 *
 * Demo phase: the OTP is a fixed code from configuration
 * (app.mobile.otp.demo-code, default 1234). Before real launch this must be
 * replaced with a random code sent over WhatsApp/SMS and the demo code
 * removed. No existing website auth behaviour is changed.
 */
@Service
public class MobileAuthService {

    static final Duration OTP_TTL = Duration.ofMinutes(5);
    static final int MAX_VERIFY_ATTEMPTS = 5;
    static final int MAX_REQUESTS_PER_WINDOW = 5;
    static final Duration REQUEST_WINDOW = Duration.ofMinutes(10);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final String demoCode;
    private final Clock clock;

    private final ConcurrentHashMap<String, OtpChallenge> challenges = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RequestWindow> requestWindows = new ConcurrentHashMap<>();

    @Autowired
    public MobileAuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            @Value("${app.mobile.otp.demo-code:1234}") String demoCode) {
        this(userRepository, passwordEncoder, jwtUtil, demoCode, Clock.systemUTC());
    }

    MobileAuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            String demoCode,
            Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.demoCode = demoCode;
        this.clock = clock;
    }

    public MobileOtpResponse requestOtp(MobileOtpRequest request) {
        String phone = normalizePhone(request.phone());
        Instant now = clock.instant();

        RequestWindow window = requestWindows.compute(phone, (key, existing) -> {
            if (existing == null || now.isAfter(existing.startedAt.plus(REQUEST_WINDOW))) {
                return new RequestWindow(now, 1);
            }
            return new RequestWindow(existing.startedAt, existing.count + 1);
        });
        if (window.count > MAX_REQUESTS_PER_WINDOW) {
            throw new BadRequestException("Too many OTP requests. Please try again later.");
        }

        challenges.put(phone, new OtpChallenge(now.plus(OTP_TTL), 0));
        return new MobileOtpResponse(
                "OTP sent. Demo mode: use the demo OTP shown in the app.",
                OTP_TTL.toSeconds(),
                true);
    }

    /**
     * Login screen pehle ye check karti hai: number registered hai ya
     * nahi. Registered nahi hai to app Sign Up par bhejti hai — bina
     * register kiye OTP login nahi hona chahiye (Guest ban jata tha).
     * Sirf haan/na jata hai, naam ya koi detail nahi.
     */
    public MobileCheckUserResponse checkUser(MobileOtpRequest request) {
        String phone = normalizePhone(request.phone());
        boolean registered = userRepository.findByPhone(phone)
                .map(MobileAuthService::isRegistered)
                .orElse(false);
        return new MobileCheckUserResponse(registered);
    }

    /**
     * Asli registration = naam wala account. "Guest" naam wali row
     * purane login se bani placeholder hai, registered nahi mani
     * jayegi — woh number Sign Up karke naam/DOB dega tabhi login
     * hoga. Owner placeholder ("Property Owner" ya owner ka naam,
     * listing/link se bana) registered hai, taaki owner apne number
     * se Partner Mode me login kar sake.
     */
    static boolean isRegistered(User user) {
        return user.getName() != null && !user.getName().isBlank()
                && !"Guest".equalsIgnoreCase(user.getName().trim());
    }

    @Transactional
    public AuthResponse verifyOtp(MobileOtpVerifyRequest request) {
        String phone = normalizePhone(request.phone());
        Instant now = clock.instant();

        OtpChallenge challenge = challenges.get(phone);
        if (challenge == null || now.isAfter(challenge.expiresAt)) {
            challenges.remove(phone);
            throw new BadCredentialsException("OTP expired. Please request a new OTP.");
        }
        if (challenge.attempts >= MAX_VERIFY_ATTEMPTS) {
            challenges.remove(phone);
            throw new BadCredentialsException("Too many wrong attempts. Please request a new OTP.");
        }
        if (!demoCode.equals(request.otp() == null ? "" : request.otp().trim())) {
            challenges.put(phone, new OtpChallenge(challenge.expiresAt, challenge.attempts + 1));
            throw new BadCredentialsException("Incorrect OTP. Please try again.");
        }
        challenges.remove(phone);

        User existing = userRepository.findByPhone(phone).orElse(null);
        User user;
        if (existing == null || !isRegistered(existing)) {
            // Bina register kiye login nahi: naya account sirf Sign Up
            // se banta hai, jahan naam + date of birth (18+) aata hai.
            // Login screen se naam/DOB nahi aata, isliye unregistered
            // number yahi ruk jayega, Guest account nahi banega.
            if (request.name() == null || request.name().isBlank()
                    || request.dateOfBirth() == null) {
                throw new BadRequestException(
                        "This number is not registered. Please Sign Up first.");
            }
            if (Period.between(request.dateOfBirth(), LocalDate.now(clock)).getYears() < 18) {
                throw new BadRequestException("You must be 18 or older to create an account.");
            }
            if (existing == null) {
                user = createMobileUser(phone, request);
            } else {
                // Purani Guest placeholder row: Sign Up par asli naam
                // bhar do, wahi account registered ho jayega.
                existing.setName(request.name().trim());
                user = userRepository.save(existing);
            }
        } else {
            user = existing;
            // Placeholder name from owner creation: take the real name
            // sent on sign-up so both modes show the same name.
            if (request.name() != null && !request.name().isBlank()
                    && "Property Owner".equals(user.getName())) {
                user.setName(request.name().trim());
                userRepository.save(user);
            }
        }
        // Legacy rejected listing sign-ups were also closed; that must
        // not block customer/partner OTP login on the same mobile.
        boolean rejectedListing = user.getRole() == Role.LISTING_PARTNER
                && "REJECTED".equals(user.getListingApprovalStatus());
        if (user.isAccountClosed() && !rejectedListing) {
            throw new AccountLockedException(
                    "This account is closed. Please contact BookFarmVilla support.");
        }
        // Listing-partner approval only gates the Listing Partner app's
        // email/password login (AuthService). Customer OTP login on the
        // same mobile must work even while that account is WAITING.
        String token = jwtUtil.generateToken(user.getId(), user.getEmail(), user.getRole().name());
        return new AuthResponse(token, user.getId(), user.getName(), user.getEmail(), user.getRole(), user.getPhone(),
                ListingPartnerService.profilePhotoDataUri(user), user.isMustChangePassword(),
                AuthResponse.resolveRoles(user.getRole(), user.isPromoPartnerEnabled()));
    }

    private User createMobileUser(String phone, MobileOtpVerifyRequest request) {
        // Naam + DOB (18+) upar verifyOtp me check ho chuka hai;
        // bina naam ke Guest account kabhi nahi banta.
        User user = new User();
        user.setName(request.name().trim());
        // Placeholder unique email: the users table requires one. Real email
        // can be collected later; this address is never mailed to.
        user.setEmail(phone + "@mobile.bookfarmvilla.local");
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setPhone(phone);
        user.setRole(Role.GUEST);
        return userRepository.save(user);
    }

    /** Returns normalized 10-digit mobile, or null if input is invalid. */
    public static String normalizePhoneSafe(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        try {
            return normalizePhone(phone);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    static String normalizePhone(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        }
        if (!digits.matches("^[6-9][0-9]{9}$")) {
            throw new BadRequestException("Enter a valid 10-digit mobile number.");
        }
        return digits;
    }

    private record OtpChallenge(Instant expiresAt, int attempts) {
    }

    private record RequestWindow(Instant startedAt, int count) {
    }
}
