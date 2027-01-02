package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.ChangePasswordRequest;
import com.bookfarmvilla.dto.request.ContentCreatorRequest;
import com.bookfarmvilla.dto.request.PublicCouponValidateRequest;
import com.bookfarmvilla.dto.response.ContentCreatorBookingDetailResponse;
import com.bookfarmvilla.dto.response.ContentCreatorDetailResponse;
import com.bookfarmvilla.dto.response.ContentCreatorSummaryResponse;
import com.bookfarmvilla.dto.response.ContentCreatorTempPasswordResponse;
import com.bookfarmvilla.dto.response.PeakPricingQuoteResponse;
import com.bookfarmvilla.dto.response.PromoPartnerBookingHistoryResponse;
import com.bookfarmvilla.dto.response.PromoPartnerEarningsResponse;
import com.bookfarmvilla.dto.response.PromoPartnerProfileResponse;
import com.bookfarmvilla.dto.response.PublicCouponValidateResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.CouponRedemption;
import com.bookfarmvilla.entity.CreatorCoupon;
import com.bookfarmvilla.entity.PartnerEarning;
import com.bookfarmvilla.entity.PayoutRequest;
import com.bookfarmvilla.entity.PricingSettings;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PayoutStatus;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.CouponRedemptionRepository;
import com.bookfarmvilla.repository.CreatorCouponRepository;
import com.bookfarmvilla.repository.PartnerEarningRepository;
import com.bookfarmvilla.repository.PayoutRequestRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import com.bookfarmvilla.util.EarningUnlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Promo Partner / Content Creator coupon system (Part C &amp; Part D).
 * Reuses existing creator_coupons, coupon_redemptions, referral_earnings,
 * users, and payout tables. Plaintext temporary passwords are NEVER stored
 * or logged anywhere.
 */
@Service
public class PromoPartnerService {

    private static final Logger log = LoggerFactory.getLogger(PromoPartnerService.class);

    public static final int MIN_PASSWORD_LENGTH = 8;

    private final CreatorCouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;
    private final ReferralEarningRepository referralEarningRepository;
    private final PartnerEarningRepository partnerEarningRepository;
    private final PayoutRequestRepository payoutRequestRepository;
    private final PropertyRepository propertyRepository;
    private final UserRepository userRepository;
    private final PeakPricingService peakPricingService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final Duration tempPasswordTtl;

    @Autowired
    public PromoPartnerService(
            CreatorCouponRepository couponRepository,
            CouponRedemptionRepository redemptionRepository,
            ReferralEarningRepository referralEarningRepository,
            PartnerEarningRepository partnerEarningRepository,
            PayoutRequestRepository payoutRequestRepository,
            PropertyRepository propertyRepository,
            UserRepository userRepository,
            PeakPricingService peakPricingService,
            PasswordEncoder passwordEncoder,
            Clock clock,
            @Value("${app.promo-partner.temp-password-expiry-hours:12}") long expiryHours) {
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
        this.referralEarningRepository = referralEarningRepository;
        this.partnerEarningRepository = partnerEarningRepository;
        this.payoutRequestRepository = payoutRequestRepository;
        this.propertyRepository = propertyRepository;
        this.userRepository = userRepository;
        this.peakPricingService = peakPricingService;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.tempPasswordTtl = Duration.ofHours(Math.max(1, expiryHours));
    }

    // =========================================================================
    // 1) PUBLIC WEBSITE COUPON VALIDATION (no creator % or personal data leaked)
    // =========================================================================

    @Transactional(readOnly = true)
    public PublicCouponValidateResponse validatePublicCoupon(PublicCouponValidateRequest request) {
        String code = normalizeCode(request.code());
        PricingAmounts amounts = resolvePricingAmounts(request);
        if (code == null) {
            return invalidPublicResponse("", amounts, "Please enter a valid coupon code.");
        }

        Optional<CreatorCoupon> found = couponRepository.findByCode(code);
        if (found.isEmpty()) {
            return invalidPublicResponse(code, amounts, "This coupon code is not valid.");
        }
        CreatorCoupon coupon = found.get();

        String error = validateCouponEligibility(
                coupon,
                amounts.venueAmount(),
                null,
                request.customerPhone(),
                request.customerEmail());
        if (error != null) {
            return invalidPublicResponse(coupon.getCode(), amounts, error);
        }

        BigDecimal discount = computeApplicableDiscount(coupon.getDiscountAmount(), amounts.totalBeforeDiscount());
        BigDecimal totalAfter = amounts.totalBeforeDiscount().subtract(discount).max(BigDecimal.ZERO);
        BigDecimal advance = calculateAdvance(totalAfter, amounts.advancePct(), amounts.advanceRounding());
        BigDecimal balance = totalAfter.subtract(advance).max(BigDecimal.ZERO);

        return new PublicCouponValidateResponse(
                true,
                coupon.getCode(),
                money(discount),
                money(amounts.totalBeforeDiscount()),
                money(totalAfter),
                money(advance),
                money(balance),
                "Coupon applied! You saved Rs. " + formatAmount(discount) + ".");
    }

    /**
     * Authoritative server-side coupon validation and redemption lock used by
     * ReservationService.submit(). Always acquires a row lock on the coupon so
     * concurrent bookings can never exceed userLimit.
     */
    @Transactional
    public CreatorCoupon lockAndValidateForBooking(
            String rawCode,
            BigDecimal venueAmount,
            User customerUser,
            String customerPhone,
            String customerEmail) {
        String code = normalizeCode(rawCode);
        if (code == null) {
            throw new BadRequestException("This coupon code is not valid.");
        }
        CreatorCoupon coupon = couponRepository.findByCodeForUpdate(code)
                .orElseThrow(() -> new BadRequestException("This coupon code is not valid."));
        String error = validateCouponEligibility(
                coupon,
                venueAmount,
                customerUser != null ? customerUser.getId() : null,
                customerPhone,
                customerEmail);
        if (error != null) {
            throw new BadRequestException(error);
        }
        return coupon;
    }

    /**
     * Records a booking's coupon redemption and automatically deactivates the
     * coupon once its usage limit is reached.
     */
    @Transactional
    public CouponRedemption recordBookingRedemption(
            CreatorCoupon coupon,
            Booking booking,
            User customerUser,
            String customerPhone,
            String customerEmail,
            BigDecimal appliedDiscount) {
        CouponRedemption redemption = new CouponRedemption();
        redemption.setCoupon(coupon);
        redemption.setUser(customerUser);
        redemption.setBooking(booking);
        redemption.setDiscountAmount(money(appliedDiscount));
        redemption.setCustomerPhone(MobileAuthService.normalizePhoneSafe(customerPhone));
        redemption.setCustomerEmail(normalizeEmail(customerEmail));
        CouponRedemption saved = redemptionRepository.save(redemption);

        long used = redemptionRepository.countByCouponId(coupon.getId());
        if (coupon.getUserLimit() != null && used >= coupon.getUserLimit() && coupon.isActive()) {
            coupon.setActive(false);
            couponRepository.save(coupon);
            log.info("Auto-deactivated coupon code={} after reaching limit={}",
                    coupon.getCode(), coupon.getUserLimit());
        }
        return saved;
    }

    public static BigDecimal computeApplicableDiscount(BigDecimal configuredDiscount, BigDecimal totalBeforeDiscount) {
        BigDecimal safeTotal = totalBeforeDiscount == null ? BigDecimal.ZERO : totalBeforeDiscount.max(BigDecimal.ZERO);
        BigDecimal safeDiscount = configuredDiscount == null ? BigDecimal.ZERO : configuredDiscount.max(BigDecimal.ZERO);
        if (safeTotal.signum() > 0 && safeDiscount.compareTo(safeTotal) > 0) {
            return money(safeTotal);
        }
        return money(safeDiscount);
    }

    /** Shared eligibility rules across website validation and booking submission. */
    private String validateCouponEligibility(
            CreatorCoupon coupon,
            BigDecimal venueAmount,
            String customerUserId,
            String rawPhone,
            String rawEmail) {
        if (!coupon.isActive()) {
            return "This coupon is no longer active.";
        }
        long usedCount = redemptionRepository.countByCouponId(coupon.getId());
        if (coupon.getUserLimit() != null && usedCount >= coupon.getUserLimit()) {
            return "This coupon has reached its usage limit.";
        }
        String phone = MobileAuthService.normalizePhoneSafe(rawPhone);
        String email = normalizeEmail(rawEmail);

        if (isSelfUse(coupon, customerUserId, phone, email)) {
            return "You cannot use your own coupon on your own booking.";
        }
        if (coupon.getMinVenueAmount() != null && coupon.getMinVenueAmount().signum() > 0
                && venueAmount != null && venueAmount.compareTo(coupon.getMinVenueAmount()) < 0) {
            return "Minimum venue amount of Rs. " + formatAmount(coupon.getMinVenueAmount())
                    + " is required for this coupon.";
        }
        if (customerUserId != null && redemptionRepository.existsByCoupon_IdAndUser_Id(coupon.getId(), customerUserId)) {
            return "You have already used this coupon.";
        }
        if (phone != null && redemptionRepository.existsByCoupon_IdAndCustomerPhone(coupon.getId(), phone)) {
            return "You have already used this coupon.";
        }
        if (phone != null) {
            Optional<User> existingByPhone = findUserByPhoneVariants(phone);
            if (existingByPhone.isPresent()
                    && redemptionRepository.existsByCoupon_IdAndUser_Id(coupon.getId(), existingByPhone.get().getId())) {
                return "You have already used this coupon.";
            }
        }
        if (email != null && redemptionRepository.existsByCoupon_IdAndCustomerEmailIgnoreCase(coupon.getId(), email)) {
            return "You have already used this coupon.";
        }
        return null;
    }

    private boolean isSelfUse(CreatorCoupon coupon, String customerUserId, String phone, String email) {
        if (customerUserId != null && coupon.getCreatorUser() != null
                && coupon.getCreatorUser().getId().equals(customerUserId)) {
            return true;
        }
        String creatorPhone = MobileAuthService.normalizePhoneSafe(coupon.getCreatorPhone());
        if (phone != null && creatorPhone != null && phone.equals(creatorPhone)) {
            return true;
        }
        String creatorEmail = normalizeEmail(coupon.getCreatorEmail());
        if (email != null && creatorEmail != null && email.equals(creatorEmail)) {
            return true;
        }
        if (email != null && coupon.getCreatorUser() != null
                && email.equals(normalizeEmail(coupon.getCreatorUser().getEmail()))) {
            return true;
        }
        return false;
    }

    // =========================================================================
    // 2) SUPER ADMIN: CONTENT CREATOR MANAGEMENT
    // =========================================================================

    @Transactional(readOnly = true)
    public List<ContentCreatorSummaryResponse> listCreators(String search) {
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        String qDigits = search == null ? "" : search.replaceAll("\\D", "");
        Instant now = Instant.now(clock);

        return couponRepository.findAllWithCreatorOrderByCreatedAtDesc().stream()
                .filter(coupon -> matchesCreatorSearch(coupon, q, qDigits))
                .map(coupon -> toSummary(coupon, now))
                .toList();
    }

    @Transactional
    public ContentCreatorSummaryResponse createCreator(ContentCreatorRequest request, String adminUserId) {
        String name = requireNonBlank(request.name(), "Creator name is required.");
        String mobile = requireValidPhone(request.mobile());
        String email = requireValidEmail(request.email());
        String code = normalizeCode(request.couponCode());
        if (code == null || code.length() < 3 || code.length() > 30) {
            throw new BadRequestException("Coupon code must be between 3 and 30 characters.");
        }
        if (couponRepository.existsByCodeIgnoreCase(code)) {
            throw new DuplicateResourceException("Coupon code already exists: " + code);
        }
        if (couponRepository.findByCreatorEmailIgnoreCase(email).isPresent()) {
            throw new DuplicateResourceException("A Content Creator account already exists with this email.");
        }
        if (couponRepository.findByCreatorPhone(mobile).isPresent()) {
            throw new DuplicateResourceException("A Content Creator account already exists with this mobile number.");
        }

        BigDecimal discount = request.discountAmount() == null
                ? CreatorCoupon.DEFAULT_DISCOUNT_AMOUNT
                : validatePositiveMoney(request.discountAmount(), "Discount amount must be greater than zero.");
        BigDecimal percent = request.earningPercent() == null
                ? CreatorCoupon.DEFAULT_EARNING_PERCENT
                : validatePercent(request.earningPercent());
        Integer userLimit = validateOptionalPositiveLimit(request.userLimit());
        BigDecimal minVenue = validateOptionalMinVenue(request.minVenueAmount());

        User creatorUser = findOrCreateCreatorUser(name, mobile, email);

        CreatorCoupon coupon = new CreatorCoupon();
        coupon.setCode(code);
        coupon.setCreatorUser(creatorUser);
        coupon.setCreatorName(name);
        coupon.setCreatorPhone(mobile);
        coupon.setCreatorEmail(email);
        coupon.setInstagramId(blankToNull(request.instagramId()));
        coupon.setFacebookId(blankToNull(request.facebookId()));
        coupon.setDiscountAmount(discount);
        coupon.setEarningPercent(percent);
        coupon.setUserLimit(userLimit);
        coupon.setMinVenueAmount(minVenue);
        coupon.setActive(request.active() == null || request.active());
        coupon.setCreatedByAdminId(adminUserId);
        coupon.setUpdatedByAdminId(adminUserId);

        CreatorCoupon saved = couponRepository.save(coupon);
        log.info("Created content creator couponId={} code={} adminUserId={}",
                saved.getId(), saved.getCode(), adminUserId);
        return toSummary(saved, Instant.now(clock));
    }

    @Transactional(readOnly = true)
    public ContentCreatorDetailResponse getCreatorDetail(String creatorId) {
        CreatorCoupon coupon = couponRepository.findByIdWithCreator(creatorId)
                .orElseThrow(() -> ResourceNotFoundException.of("Content creator", creatorId));
        Instant now = Instant.now(clock);

        long usedCount = redemptionRepository.countByCouponId(coupon.getId());
        List<CouponRedemption> redemptions = redemptionRepository.findByCouponIdWithBookingAndProperty(coupon.getId());
        Map<String, ReferralEarning> earningByBookingId = referralEarningRepository
                .findByCouponId(coupon.getId()).stream()
                .filter(e -> e.getBooking() != null)
                .collect(Collectors.toMap(e -> e.getBooking().getId(), e -> e, (a, b) -> a));

        User creatorUser = coupon.getCreatorUser();
        PromoBalance balance = creatorUser != null
                ? computePromoBalance(creatorUser.getId(), coupon.getId(), now)
                : PromoBalance.empty();

        List<ContentCreatorBookingDetailResponse> bookings = redemptions.stream()
                .map(r -> toAdminBookingDetail(r, earningByBookingId.get(r.getBooking() != null ? r.getBooking().getId() : null), now))
                .toList();

        return new ContentCreatorDetailResponse(
                coupon.getId(),
                creatorUser != null ? creatorUser.getId() : null,
                coupon.getCreatorName(),
                coupon.getCreatorPhone(),
                coupon.getCreatorEmail(),
                coupon.getInstagramId(),
                coupon.getFacebookId(),
                coupon.getCode(),
                money(coupon.getDiscountAmount()),
                coupon.getEarningPercent(),
                usedCount,
                coupon.getUserLimit(),
                coupon.getMinVenueAmount(),
                coupon.isActive(),
                creatorUser != null && creatorUser.isMustChangePassword(),
                usedCount > 0,
                balance.totalEarning(),
                balance.locked(),
                balance.available(),
                balance.withdrawn(),
                balance.pendingPayout(),
                balance.remainingBalance(),
                bookings.size(),
                coupon.getCreatedAt(),
                bookings);
    }

    @Transactional
    public ContentCreatorSummaryResponse updateCreator(String creatorId, ContentCreatorRequest request, String adminUserId) {
        CreatorCoupon coupon = couponRepository.findByIdWithCreator(creatorId)
                .orElseThrow(() -> ResourceNotFoundException.of("Content creator", creatorId));
        long usedCount = redemptionRepository.countByCouponId(coupon.getId());
        boolean identityLocked = usedCount > 0;

        if (request.couponCode() != null && !request.couponCode().isBlank()) {
            String newCode = normalizeCode(request.couponCode());
            if (!newCode.equals(coupon.getCode())) {
                if (identityLocked) {
                    throw new BadRequestException(
                            "Coupon code cannot be changed after it has been used.");
                }
                if (newCode.length() < 3 || newCode.length() > 30) {
                    throw new BadRequestException("Coupon code must be between 3 and 30 characters.");
                }
                if (couponRepository.existsByCodeIgnoreCase(newCode)) {
                    throw new DuplicateResourceException("Coupon code already exists: " + newCode);
                }
                coupon.setCode(newCode);
            }
        }

        if (request.mobile() != null && !request.mobile().isBlank()) {
            String newMobile = requireValidPhone(request.mobile());
            if (!newMobile.equals(MobileAuthService.normalizePhoneSafe(coupon.getCreatorPhone()))) {
                if (identityLocked) {
                    throw new BadRequestException(
                            "Creator mobile number cannot be changed after the coupon has been used.");
                }
                couponRepository.findByCreatorPhone(newMobile)
                        .filter(other -> !other.getId().equals(coupon.getId()))
                        .ifPresent(other -> {
                            throw new DuplicateResourceException("A Content Creator already uses this mobile number.");
                        });
                coupon.setCreatorPhone(newMobile);
                if (coupon.getCreatorUser() != null && coupon.getCreatorUser().getRole() == Role.PROMO_PARTNER) {
                    coupon.getCreatorUser().setPhone(newMobile);
                    userRepository.save(coupon.getCreatorUser());
                }
            }
        }

        if (request.email() != null && !request.email().isBlank()) {
            String newEmail = requireValidEmail(request.email());
            if (!newEmail.equals(normalizeEmail(coupon.getCreatorEmail()))) {
                if (identityLocked) {
                    throw new BadRequestException(
                            "Creator email cannot be changed after the coupon has been used.");
                }
                couponRepository.findByCreatorEmailIgnoreCase(newEmail)
                        .filter(other -> !other.getId().equals(coupon.getId()))
                        .ifPresent(other -> {
                            throw new DuplicateResourceException("A Content Creator already uses this email.");
                        });
                coupon.setCreatorEmail(newEmail);
                if (coupon.getCreatorUser() != null && coupon.getCreatorUser().getRole() == Role.PROMO_PARTNER) {
                    coupon.getCreatorUser().setEmail(newEmail);
                    userRepository.save(coupon.getCreatorUser());
                }
            }
        }

        if (request.name() != null && !request.name().isBlank()) {
            coupon.setCreatorName(request.name().trim());
        }
        if (request.instagramId() != null) {
            coupon.setInstagramId(blankToNull(request.instagramId()));
        }
        if (request.facebookId() != null) {
            coupon.setFacebookId(blankToNull(request.facebookId()));
        }
        if (request.discountAmount() != null) {
            coupon.setDiscountAmount(validatePositiveMoney(request.discountAmount(),
                    "Discount amount must be greater than zero."));
        }
        if (request.earningPercent() != null) {
            coupon.setEarningPercent(validatePercent(request.earningPercent()));
        }
        if (request.userLimit() != null) {
            coupon.setUserLimit(validateOptionalPositiveLimit(request.userLimit()));
        }
        if (request.minVenueAmount() != null) {
            coupon.setMinVenueAmount(validateOptionalMinVenue(request.minVenueAmount()));
        }
        if (request.active() != null) {
            coupon.setActive(request.active());
        }
        if (coupon.getUserLimit() != null && usedCount >= coupon.getUserLimit()) {
            coupon.setActive(false);
        }
        coupon.setUpdatedByAdminId(adminUserId);
        return toSummary(couponRepository.save(coupon), Instant.now(clock));
    }

    @Transactional
    public ContentCreatorTempPasswordResponse issueTemporaryPassword(String creatorId, String adminUserId) {
        CreatorCoupon coupon = couponRepository.findByIdWithCreator(creatorId)
                .orElseThrow(() -> ResourceNotFoundException.of("Content creator", creatorId));
        User admin = userRepository.findById(adminUserId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));

        User creatorUser = coupon.getCreatorUser();
        if (creatorUser == null) {
            String email = requireValidEmail(coupon.getCreatorEmail());
            creatorUser = findOrCreateCreatorUser(coupon.getCreatorName(), coupon.getCreatorPhone(), email);
            coupon.setCreatorUser(creatorUser);
            couponRepository.save(coupon);
        }

        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(tempPasswordTtl);
        String tempPassword = ListingPartnerPasswordService.generateTemporaryPassword();

        creatorUser.setPasswordHash(passwordEncoder.encode(tempPassword));
        creatorUser.setMustChangePassword(true);
        creatorUser.setTempPasswordIssuedAt(now);
        creatorUser.setTempPasswordExpiresAt(expiresAt);
        creatorUser.setTempPasswordIssuedByUserId(admin.getId());
        creatorUser.setPromoPartnerEnabled(true);
        creatorUser.setFailedLoginAttempts(0);
        userRepository.save(creatorUser);

        // NEVER log tempPassword!
        log.info("Issued promo partner temporary password creatorId={} userId={} adminUserId={} expiresAt={}",
                coupon.getId(), creatorUser.getId(), admin.getId(), expiresAt);

        return new ContentCreatorTempPasswordResponse(
                coupon.getId(),
                creatorUser.getId(),
                coupon.getCreatorName(),
                creatorUser.getEmail(),
                creatorUser.getPhone(),
                tempPassword,
                expiresAt,
                true,
                admin.getId(),
                admin.getName());
    }

    // =========================================================================
    // 3) PROMO PARTNER MOBILE APP ENDPOINTS (strictly scoped to own userId)
    // =========================================================================

    @Transactional(readOnly = true)
    public PromoPartnerProfileResponse getProfile(String userId) {
        User user = requirePromoUser(userId);
        CreatorCoupon coupon = findOwnCoupon(user);
        return new PromoPartnerProfileResponse(
                coupon != null ? coupon.getCreatorName() : user.getName(),
                user.getPhone(),
                user.getEmail(),
                coupon != null ? coupon.getInstagramId() : null,
                coupon != null ? coupon.getFacebookId() : null,
                coupon != null ? coupon.getCode() : null,
                coupon != null ? money(coupon.getDiscountAmount()) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                coupon != null ? coupon.getEarningPercent() : CreatorCoupon.DEFAULT_EARNING_PERCENT.setScale(2, RoundingMode.HALF_UP),
                user.isMustChangePassword());
    }

    @Transactional(readOnly = true)
    public PromoPartnerEarningsResponse getEarnings(String userId) {
        User user = requirePromoUser(userId);
        CreatorCoupon coupon = findOwnCoupon(user);
        Instant now = Instant.now(clock);
        PromoBalance balance = computePromoBalance(userId, coupon != null ? coupon.getId() : null, now);
        long usedCount = coupon != null ? redemptionRepository.countByCouponId(coupon.getId()) : 0L;
        Integer limit = coupon != null ? coupon.getUserLimit() : null;

        return new PromoPartnerEarningsResponse(
                balance.locked(),
                balance.available(),
                balance.totalEarning(),
                balance.withdrawn(),
                balance.totalBookings(),
                usedCount,
                limit);
    }

    @Transactional(readOnly = true)
    public List<PromoPartnerBookingHistoryResponse> getBookingHistory(String userId) {
        User user = requirePromoUser(userId);
        CreatorCoupon coupon = findOwnCoupon(user);
        Instant now = Instant.now(clock);

        List<ReferralEarning> earnings = referralEarningRepository
                .findByEarnerUserIdAndSourceType(userId, ReferralEarningSource.CREATOR_COUPON);
        Map<String, ReferralEarning> earningByBookingId = earnings.stream()
                .filter(e -> e.getBooking() != null)
                .collect(Collectors.toMap(e -> e.getBooking().getId(), e -> e, (a, b) -> a));

        BigDecimal totalPaid = payoutRequestRepository.findByUserId(userId).stream()
                .filter(p -> p.getStatus() == PayoutStatus.PAID)
                .map(PayoutRequest::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Determine Paid vs Available chronologically (oldest unlocked first).
        Set<String> paidBookingIds = new HashSet<>();
        BigDecimal runningPaid = totalPaid;
        List<ReferralEarning> unlockedOldestFirst = earnings.stream()
                .filter(e -> !e.isCancelled() && e.isAvailableAt(now) && e.getAmount() != null && e.getAmount().signum() > 0)
                .sorted(Comparator.comparing(ReferralEarning::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        for (ReferralEarning e : unlockedOldestFirst) {
            if (runningPaid.compareTo(e.getAmount()) >= 0) {
                runningPaid = runningPaid.subtract(e.getAmount());
                if (e.getBooking() != null) {
                    paidBookingIds.add(e.getBooking().getId());
                }
            }
        }

        List<PromoPartnerBookingHistoryResponse> rows = new ArrayList<>();
        if (coupon != null) {
            for (CouponRedemption redemption : redemptionRepository.findByCouponIdWithBookingAndProperty(coupon.getId())) {
                Booking booking = redemption.getBooking();
                if (booking == null) {
                    continue;
                }
                ReferralEarning earning = earningByBookingId.get(booking.getId());
                boolean cancelled = isBookingIneligible(booking);
                BigDecimal venueAmount = earning != null
                        ? earning.getVenueAmount()
                        : MobileReferralService.venueAmount(booking);
                BigDecimal earningAmount = cancelled
                        ? BigDecimal.ZERO
                        : (earning != null ? earning.getAmount() : BigDecimal.ZERO);
                String status;
                if (cancelled) {
                    status = "Cancelled";
                } else if (earning == null) {
                    status = "Locked";
                } else if (paidBookingIds.contains(booking.getId())) {
                    status = "Paid";
                } else if (earning.isAvailableAt(now)) {
                    status = "Available";
                } else {
                    status = "Locked";
                }

                // STRICT PRIVACY: customer code title ONLY — never originalPropertyName!
                String publicPropertyName = booking.getProperty() != null
                        ? booking.getProperty().getTitle()
                        : null;
                rows.add(new PromoPartnerBookingHistoryResponse(
                        booking.getId(),
                        publicPropertyName,
                        booking.getBookingDate(),
                        money(venueAmount),
                        money(redemption.getDiscountAmount()),
                        money(earningAmount),
                        status));
            }
        }
        return rows;
    }

    @Transactional
    public Map<String, Object> changePassword(String userId, ChangePasswordRequest request) {
        User user = requirePromoUser(userId);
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

        log.info("Promo partner changed password userId={}", user.getId());
        return Map.of(
                "message", "Password changed successfully.",
                "mustChangePassword", false);
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private PromoBalance computePromoBalance(String userId, String couponId, Instant now) {
        BigDecimal locked = BigDecimal.ZERO;
        BigDecimal unlocked = BigDecimal.ZERO;
        int totalBookings = 0;

        List<ReferralEarning> earnings = referralEarningRepository
                .findByEarnerUserIdAndSourceType(userId, ReferralEarningSource.CREATOR_COUPON);
        for (ReferralEarning e : earnings) {
            if (couponId != null && e.getCoupon() != null && !couponId.equals(e.getCoupon().getId())) {
                continue;
            }
            if (e.isCancelled()) {
                continue;
            }
            totalBookings++;
            if (e.isAvailableAt(now)) {
                unlocked = unlocked.add(e.getAmount());
            } else {
                locked = locked.add(e.getAmount());
            }
        }

        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalPending = BigDecimal.ZERO;
        for (PayoutRequest p : payoutRequestRepository.findByUserId(userId)) {
            if (p.getStatus() == PayoutStatus.PAID) {
                totalPaid = totalPaid.add(p.getAmount());
            } else if (p.getStatus() == PayoutStatus.REQUESTED) {
                totalPending = totalPending.add(p.getAmount());
            }
        }

        BigDecimal overallUnlocked = computeOverallUnlocked(userId, now);
        BigDecimal overallAvailable = overallUnlocked.subtract(totalPaid).subtract(totalPending).max(BigDecimal.ZERO);
        BigDecimal promoAvailable = unlocked.subtract(totalPaid).subtract(totalPending).max(BigDecimal.ZERO)
                .min(overallAvailable);
        BigDecimal totalEarning = locked.add(unlocked);
        BigDecimal remaining = locked.add(promoAvailable);

        return new PromoBalance(
                money(locked),
                money(promoAvailable),
                money(totalEarning),
                money(totalPaid),
                money(totalPending),
                money(remaining),
                totalBookings);
    }

    private BigDecimal computeOverallUnlocked(String userId, Instant now) {
        BigDecimal unlocked = BigDecimal.ZERO;
        for (PartnerEarning pe : partnerEarningRepository.findByPartnerUserId(userId)) {
            if (pe.getBooking() != null && isBookingIneligible(pe.getBooking())) {
                continue;
            }
            if (!now.isBefore(pe.getWithdrawalOpensAt())) {
                unlocked = unlocked.add(pe.getWithdrawalShareAmount());
            }
            if (EarningUnlock.isOpen(pe.getLockedOpensAt(), pe.getBooking(), now)) {
                unlocked = unlocked.add(pe.getLockedAmount());
            }
        }
        for (ReferralEarning re : referralEarningRepository.findByEarnerUserId(userId)) {
            if (re.isCancelled()) {
                continue;
            }
            if (re.isAvailableAt(now)) {
                unlocked = unlocked.add(re.getAmount());
            }
        }
        return unlocked;
    }

    private ContentCreatorSummaryResponse toSummary(CreatorCoupon coupon, Instant now) {
        long used = redemptionRepository.countByCouponId(coupon.getId());
        BigDecimal totalEarning = referralEarningRepository.findByCouponId(coupon.getId()).stream()
                .filter(e -> !e.isCancelled())
                .map(ReferralEarning::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        User user = coupon.getCreatorUser();
        return new ContentCreatorSummaryResponse(
                coupon.getId(),
                user != null ? user.getId() : null,
                coupon.getCreatorName(),
                coupon.getCreatorPhone(),
                coupon.getCreatorEmail(),
                coupon.getInstagramId(),
                coupon.getFacebookId(),
                coupon.getCode(),
                money(coupon.getDiscountAmount()),
                coupon.getEarningPercent(),
                used,
                coupon.getUserLimit(),
                coupon.getMinVenueAmount(),
                money(totalEarning),
                coupon.isActive(),
                user != null && user.isMustChangePassword(),
                coupon.getCreatedAt());
    }

    private ContentCreatorBookingDetailResponse toAdminBookingDetail(
            CouponRedemption redemption, ReferralEarning earning, Instant now) {
        Booking booking = redemption.getBooking();
        boolean cancelled = booking == null || isBookingIneligible(booking);
        BigDecimal venueAmount = earning != null
                ? earning.getVenueAmount()
                : (booking != null ? MobileReferralService.venueAmount(booking) : BigDecimal.ZERO);
        BigDecimal earningAmount = cancelled
                ? BigDecimal.ZERO
                : (earning != null ? earning.getAmount() : BigDecimal.ZERO);
        String earningStatus;
        if (cancelled) {
            earningStatus = "Cancelled";
        } else if (earning == null) {
            earningStatus = "Unpaid";
        } else if (earning.isAvailableAt(now)) {
            earningStatus = "Available";
        } else {
            earningStatus = "Locked";
        }
        String propertyName = booking != null && booking.getProperty() != null
                ? booking.getProperty().getTitle()
                : null;
        return new ContentCreatorBookingDetailResponse(
                booking != null ? booking.getId() : null,
                booking != null ? booking.getBookingNumber() : null,
                propertyName,
                booking != null ? booking.getBookingDate() : null,
                booking != null ? booking.getCheckInDate() : null,
                booking != null ? booking.getCheckOutDate() : null,
                money(venueAmount),
                money(redemption.getDiscountAmount()),
                money(earningAmount),
                booking != null ? booking.getStatus() : null,
                booking != null ? booking.getPaymentStatus() : null,
                earningStatus);
    }

    private User findOrCreateCreatorUser(String name, String mobile, String email) {
        User byEmail = userRepository.findByEmail(email).orElse(null);
        User byMobile = findUserByPhoneVariants(mobile).orElse(null);

        if (byEmail != null && byMobile != null && !byEmail.getId().equals(byMobile.getId())) {
            throw new DuplicateResourceException(
                    "Email and mobile belong to two different existing accounts. Please verify details.");
        }

        User existing = byEmail != null ? byEmail : byMobile;
        if (existing != null) {
            if (existing.isAccountClosed()) {
                throw new BadRequestException("This account is closed. Please reactivate it first.");
            }
            if (existing.getRole() == Role.ADMIN || existing.getRole() == Role.STAFF) {
                throw new BadRequestException("Cannot convert an Admin/Staff account into a Content Creator.");
            }
            existing.setPromoPartnerEnabled(true);
            // Upgrade OTP-only GUEST placeholder to PROMO_PARTNER so email+password login works
            // while keeping same userId & OTP login intact. Preserve LISTING_PARTNER role for dual-role users.
            if (existing.getRole() == Role.GUEST) {
                existing.setRole(Role.PROMO_PARTNER);
                existing.setEmail(email);
                if (existing.getPhone() == null || existing.getPhone().isBlank()) {
                    existing.setPhone(mobile);
                }
            }
            return userRepository.save(existing);
        }

        User created = new User();
        created.setName(name);
        created.setEmail(email);
        created.setPhone(mobile);
        created.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        created.setRole(Role.PROMO_PARTNER);
        created.setPromoPartnerEnabled(true);
        created.setAccountClosed(false);
        created.setListingApprovalStatus("APPROVED");
        return userRepository.save(created);
    }

    private User requirePromoUser(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        if (user.isAccountClosed()) {
            throw new BadRequestException("This account is closed. Please contact BookFarmVilla support.");
        }
        if (!user.hasPromoPartnerAccess()) {
            throw new BadRequestException("This account is not a promo partner account.");
        }
        return user;
    }

    private CreatorCoupon findOwnCoupon(User user) {
        return couponRepository.findByCreatorUser_Id(user.getId())
                .or(() -> {
                    String phone = MobileAuthService.normalizePhoneSafe(user.getPhone());
                    return phone != null ? couponRepository.findByCreatorPhone(phone) : Optional.empty();
                })
                .orElse(null);
    }

    private Optional<User> findUserByPhoneVariants(String mobile) {
        return userRepository.findFirstByPhoneInOrderByCreatedAtAsc(
                List.of(mobile, "+91" + mobile, "91" + mobile));
    }

    private PricingAmounts resolvePricingAmounts(PublicCouponValidateRequest request) {
        PricingSettings settings = peakPricingService.getOrDefaultSettings();
        BigDecimal advPct = settings.getAdvancePercentage() != null
                ? settings.getAdvancePercentage()
                : PricingSettings.DEFAULT_ADVANCE_PCT;
        BigDecimal advRounding = settings.getAdvanceRounding() != null
                ? settings.getAdvanceRounding()
                : PricingSettings.DEFAULT_ADVANCE_ROUNDING;

        if (request.propertyId() != null && !request.propertyId().isBlank()
                && request.checkInDate() != null && request.checkOutDate() != null) {
            Property property = propertyRepository.findById(request.propertyId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Property", request.propertyId()));
            if (property.getStatus() != ListingStatus.ACTIVE) {
                throw new BadRequestException("This property is not available for reservation.");
            }
            PeakPricingQuoteResponse quote = peakPricingService.buildQuote(
                    property, request.checkInDate(), request.checkOutDate());
            BigDecimal venue = quote.grandTotal();
            return new PricingAmounts(venue, BigDecimal.ZERO, venue, quote.advancePercentage(), quote.advanceRounding());
        }

        BigDecimal venue = request.venueAmount() == null ? BigDecimal.ZERO : request.venueAmount().max(BigDecimal.ZERO);
        BigDecimal gst = request.gstAmount() == null ? BigDecimal.ZERO : request.gstAmount().max(BigDecimal.ZERO);
        return new PricingAmounts(venue, gst, venue.add(gst), advPct, advRounding);
    }

    private PublicCouponValidateResponse invalidPublicResponse(String code, PricingAmounts amounts, String message) {
        BigDecimal total = amounts.totalBeforeDiscount();
        BigDecimal advance = calculateAdvance(total, amounts.advancePct(), amounts.advanceRounding());
        return new PublicCouponValidateResponse(
                false,
                code,
                money(BigDecimal.ZERO),
                money(total),
                money(total),
                money(advance),
                money(total.subtract(advance).max(BigDecimal.ZERO)),
                message);
    }

    private BigDecimal calculateAdvance(BigDecimal total, BigDecimal advPct, BigDecimal advRounding) {
        return peakPricingService.calculateAdvanceAmount(total, advPct, advRounding);
    }

    private boolean matchesCreatorSearch(CreatorCoupon coupon, String q, String qDigits) {
        if (q.isEmpty()) {
            return true;
        }
        return (coupon.getCreatorName() != null && coupon.getCreatorName().toLowerCase(Locale.ROOT).contains(q))
                || (coupon.getCode() != null && coupon.getCode().toLowerCase(Locale.ROOT).contains(q))
                || (coupon.getCreatorEmail() != null && coupon.getCreatorEmail().toLowerCase(Locale.ROOT).contains(q))
                || (coupon.getCreatorPhone() != null && coupon.getCreatorPhone().contains(q))
                || (!qDigits.isEmpty() && coupon.getCreatorPhone() != null && coupon.getCreatorPhone().contains(qDigits));
    }

    private static boolean isBookingIneligible(Booking booking) {
        return booking.getStatus() == BookingStatus.CANCELLED
                || booking.getPaymentStatus() == PaymentStatus.REFUNDED
                || booking.getPaymentStatus() == PaymentStatus.UNPAID;
    }

    private static String normalizeCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static String normalizeEmail(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static String requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(message);
        }
        return value.trim();
    }

    private static String requireValidPhone(String raw) {
        String phone = MobileAuthService.normalizePhoneSafe(raw);
        if (phone == null) {
            throw new BadRequestException("Enter a valid 10-digit mobile number.");
        }
        return phone;
    }

    private static String requireValidEmail(String raw) {
        String email = normalizeEmail(raw);
        if (email == null || !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new BadRequestException("Enter a valid email address.");
        }
        return email;
    }

    private static BigDecimal validatePositiveMoney(BigDecimal value, String message) {
        if (value.signum() <= 0) {
            throw new BadRequestException(message);
        }
        return money(value);
    }

    private static BigDecimal validatePercent(BigDecimal value) {
        if (value.signum() < 0 || value.compareTo(new BigDecimal("100")) > 0) {
            throw new BadRequestException("Earning percent must be between 0 and 100.");
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static Integer validateOptionalPositiveLimit(Integer limit) {
        if (limit == null) {
            return null;
        }
        if (limit <= 0) {
            throw new BadRequestException("Coupon user limit must be greater than zero.");
        }
        return limit;
    }

    private static BigDecimal validateOptionalMinVenue(BigDecimal minVenue) {
        if (minVenue == null) {
            return null;
        }
        if (minVenue.signum() < 0) {
            throw new BadRequestException("Minimum venue amount cannot be negative.");
        }
        return money(minVenue);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private static String formatAmount(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private record PricingAmounts(
            BigDecimal venueAmount,
            BigDecimal gstAmount,
            BigDecimal totalBeforeDiscount,
            BigDecimal advancePct,
            BigDecimal advanceRounding
    ) {
    }

    private record PromoBalance(
            BigDecimal locked,
            BigDecimal available,
            BigDecimal totalEarning,
            BigDecimal withdrawn,
            BigDecimal pendingPayout,
            BigDecimal remainingBalance,
            int totalBookings
    ) {
        static PromoBalance empty() {
            BigDecimal z = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            return new PromoBalance(z, z, z, z, z, z, 0);
        }
    }
}
