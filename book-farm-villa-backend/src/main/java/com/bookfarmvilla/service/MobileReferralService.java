package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.AdminReferralSettingsRequest;
import com.bookfarmvilla.dto.request.CreateCreatorCouponRequest;
import com.bookfarmvilla.dto.request.SetListingReferrerRequest;
import com.bookfarmvilla.dto.response.AdminCreatorCouponResponse;
import com.bookfarmvilla.dto.response.AdminReferralSettingsResponse;
import com.bookfarmvilla.dto.response.ApplyReferralCodeResponse;
import com.bookfarmvilla.dto.response.CouponValidateResponse;
import com.bookfarmvilla.dto.response.ListingReferrerResponse;
import com.bookfarmvilla.dto.response.MobileReferralResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.CouponRedemption;
import com.bookfarmvilla.entity.CreatorCoupon;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.ReferralJoin;
import com.bookfarmvilla.entity.ReferralProfile;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.CouponRedemptionRepository;
import com.bookfarmvilla.repository.CreatorCouponRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.ReferralJoinRepository;
import com.bookfarmvilla.repository.ReferralProfileRepository;
import com.bookfarmvilla.repository.UserRepository;
import com.bookfarmvilla.util.EarningUnlock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Mobile Refer &amp; Earn (Slice 4). Separate from the website lead
 * referral ({@code Referral}/{@code ReferralService}), which is untouched.
 *
 * Rules: every user gets a generated referral code. A referred friend's
 * FIRST confirmed booking earns the referrer their earning percent
 * (default 2%) of the venue amount - excluding GST and coupon/discount,
 * same base as Slice 3 (venue = amount + discount - GST). Never on one's
 * own booking/code/coupon. Default limit 5 referred people; creators are
 * unlimited with an admin-set percent. Creator coupons are admin-created
 * (default Rs 1000, discount after GST so the earning base is unchanged),
 * one use per customer, optional user limit; the creator earns their
 * percent (default 2%) of the venue amount. A property's listing
 * referrer (admin-attached only) earns 1% of the venue amount on EVERY
 * booking of that property.
 *
 * Earnings are pending until the partner taps Check-out (opens
 * immediately) or 36 hours after the booking date (Nitin rule, 29
 * Dec), like Slice 3's locked part - see EarningUnlock. A booking
 * marked COMPLETED releases earnings immediately; cancelled bookings
 * count towards no balance.
 *
 * Available referral/creator/listing earnings join the same payout
 * balance as partner earnings (see PartnerMoneyService.balance), so the
 * existing payout-details + payout-request flow withdraws them; no
 * separate referral wallet.
 */
@Service
public class MobileReferralService {

    static final BigDecimal LISTING_PERCENT = new BigDecimal("1");
    private static final List<BookingStatus> EARNED_STATUSES =
            List.of(BookingStatus.CONFIRMED, BookingStatus.COMPLETED);
    // No 0/O/1/I so codes are easy to read out and type.
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;

    private final ReferralProfileRepository profileRepository;
    private final ReferralJoinRepository joinRepository;
    private final CreatorCouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;
    private final ReferralEarningRepository earningRepository;
    private final BookingRepository bookingRepository;
    private final PropertyRepository propertyRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private InAppNotificationService inAppNotificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }
    private final SecureRandom random = new SecureRandom();

    public MobileReferralService(ReferralProfileRepository profileRepository,
                                 ReferralJoinRepository joinRepository,
                                 CreatorCouponRepository couponRepository,
                                 CouponRedemptionRepository redemptionRepository,
                                 ReferralEarningRepository earningRepository,
                                 BookingRepository bookingRepository,
                                 PropertyRepository propertyRepository,
                                 UserRepository userRepository,
                                 Clock clock) {
        this.profileRepository = profileRepository;
        this.joinRepository = joinRepository;
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
        this.earningRepository = earningRepository;
        this.bookingRepository = bookingRepository;
        this.propertyRepository = propertyRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /** Own code (generated on first open), limit, joined count and earnings. */
    @Transactional
    public MobileReferralResponse getMyReferral(String userId) {
        ReferralProfile profile = profileFor(userId);
        long joined = joinRepository.countByReferrerUserId(userId);
        Instant now = Instant.now(clock);
        BigDecimal pending = BigDecimal.ZERO;
        BigDecimal available = BigDecimal.ZERO;
        BigDecimal listingPending = BigDecimal.ZERO;
        BigDecimal listingAvailable = BigDecimal.ZERO;
        for (ReferralEarning earning : earningRepository.findByEarnerUserId(userId)) {
            if (earning.isCancelled()) {
                continue;
            }
            boolean isAvailable = earning.isAvailableAt(now);
            if (isAvailable) {
                available = available.add(earning.getAmount());
            } else {
                pending = pending.add(earning.getAmount());
            }
            if (earning.getSourceType() == ReferralEarningSource.LISTING) {
                if (isAvailable) {
                    listingAvailable = listingAvailable.add(earning.getAmount());
                } else {
                    listingPending = listingPending.add(earning.getAmount());
                }
            }
        }
        Long remaining = profile.isUnlimited()
                ? null
                : Math.max(0L, profile.getReferralLimit() - joined);
        return new MobileReferralResponse(
                profile.getCode(),
                profile.getReferralLimit(),
                profile.isUnlimited(),
                profile.isCreator(),
                profile.getEarningPercent(),
                joined,
                remaining,
                pending,
                available,
                pending.add(available),
                listingPending,
                listingAvailable,
                listingPending.add(listingAvailable));
    }

    /**
     * Friend applies a referral code. Meant for sign-up / before the first
     * booking (the app can also send the code with OTP sign-up later and
     * call this right after account creation - same checks). Blocked:
     * own code, already referred once, referrer's limit reached, or the
     * friend has already had a confirmed/completed booking.
     */
    @Transactional
    public ApplyReferralCodeResponse applyCode(String userId, String rawCode) {
        String code = normalizeCode(rawCode);
        ReferralProfile referrerProfile = profileRepository.findByCode(code)
                .orElseThrow(() -> new BadRequestException("This referral code is not valid"));
        User referrer = referrerProfile.getUser();
        if (referrer.getId().equals(userId)) {
            throw new BadRequestException("You cannot use your own referral code");
        }
        if (joinRepository.findByReferredUserId(userId).isPresent()) {
            throw new BadRequestException("A referral code has already been applied to your account");
        }
        if (bookingRepository.existsByCustomerUser_IdAndStatusIn(userId, EARNED_STATUSES)) {
            throw new BadRequestException(
                    "Referral code can only be applied before your first booking");
        }
        if (!referrerProfile.isUnlimited()
                && joinRepository.countByReferrerUserId(referrer.getId())
                        >= referrerProfile.getReferralLimit()) {
            throw new BadRequestException("This referral code has reached its limit");
        }
        User referred = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        ReferralJoin join = new ReferralJoin();
        join.setReferrerUser(referrer);
        join.setReferredUser(referred);
        joinRepository.save(join);
        return new ApplyReferralCodeResponse(true, referrer.getName(),
                "Referral code applied");
    }

    /**
     * Checks a creator coupon for this customer without consuming it.
     * Invalid cases return valid=false with a reason the app can show.
     */
    @Transactional(readOnly = true)
    public CouponValidateResponse validateCoupon(String userId, String rawCode) {
        String code = normalizeCode(rawCode);
        Optional<CreatorCoupon> found = couponRepository.findByCode(code);
        if (found.isEmpty()) {
            return new CouponValidateResponse(false, code, null, "This coupon code is not valid");
        }
        CreatorCoupon coupon = found.get();
        String problem = couponProblem(userId, coupon);
        if (problem != null) {
            return new CouponValidateResponse(false, code, null, problem);
        }
        return new CouponValidateResponse(true, code, coupon.getDiscountAmount(),
                "Coupon applied");
    }

    /**
     * Records that a customer used a creator coupon on a booking. This is
     * the booking-flow hook: call it when the booking is created with a
     * coupon (the mobile booking request does not carry a coupon code
     * yet, so today only validate is wired to an endpoint; redemption +
     * creator earning activate once the booking flow passes the code).
     * Enforces the same rules as validate, plus one coupon per booking.
     */
    @Transactional
    public CouponRedemption redeemCoupon(String userId, String rawCode, Booking booking) {
        String code = normalizeCode(rawCode);
        CreatorCoupon coupon = couponRepository.findByCode(code)
                .orElseThrow(() -> new BadRequestException("This coupon code is not valid"));
        String problem = couponProblem(userId, coupon);
        if (problem != null) {
            throw new BadRequestException(problem);
        }
        if (booking != null && booking.getId() != null
                && redemptionRepository.findByBookingId(booking.getId()).isPresent()) {
            throw new BadRequestException("A coupon has already been applied to this booking");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        CouponRedemption redemption = new CouponRedemption();
        redemption.setCoupon(coupon);
        redemption.setUser(user);
        redemption.setBooking(booking);
        redemption.setDiscountAmount(coupon.getDiscountAmount());
        return redemptionRepository.save(redemption);
    }

    private String couponProblem(String userId, CreatorCoupon coupon) {
        if (!coupon.isActive()) {
            return "This coupon is no longer active";
        }
        if (isCouponOwner(userId, coupon)) {
            return "You cannot use your own coupon";
        }
        if (redemptionRepository.existsByCoupon_IdAndUser_Id(coupon.getId(), userId)) {
            return "You have already used this coupon";
        }
        if (coupon.getUserLimit() != null
                && redemptionRepository.countByCouponId(coupon.getId()) >= coupon.getUserLimit()) {
            return "This coupon has reached its user limit";
        }
        return null;
    }

    private boolean isCouponOwner(String userId, CreatorCoupon coupon) {
        if (coupon.getCreatorUser() != null && coupon.getCreatorUser().getId().equals(userId)) {
            return true;
        }
        // Creator onboarded by mobile only: same number = own coupon.
        return userRepository.findById(userId)
                .map(user -> user.getPhone() != null
                        && normalizePhone(user.getPhone()).equals(normalizePhone(coupon.getCreatorPhone())))
                .orElse(false);
    }

    /**
     * Records every Refer &amp; Earn earning a booking creates: referrer
     * (friend's first confirmed booking only), coupon creator (when a
     * redemption exists for the booking) and listing referrer (every
     * booking). Idempotent per (booking, source): calling again - e.g.
     * confirmPayment then admin marking COMPLETED - creates nothing new.
     * No-op for cancelled bookings and non-positive venue amounts, so
     * callers in the existing booking flow can never break because of
     * Refer &amp; Earn. Hooked into BookingService.confirmPayment and
     * into admin update when status becomes COMPLETED.
     */
    @Transactional
    public List<ReferralEarning> recordBookingEarning(Booking booking) {
        List<ReferralEarning> created = new ArrayList<>();
        if (booking == null || booking.getId() == null
                || booking.getStatus() == BookingStatus.CANCELLED
                // Earning sirf paid / partially paid booking par banti
                // hai; unpaid ya refunded par kuch record nahi hoga.
                || (booking.getPaymentStatus() != PaymentStatus.PAID
                        && booking.getPaymentStatus() != PaymentStatus.PARTIALLY_PAID)) {
            return created;
        }
        BigDecimal venueAmount = venueAmount(booking);
        if (venueAmount.signum() <= 0) {
            return created;
        }
        Instant availableAt = availableAt(booking);
        recordReferralEarning(booking, venueAmount, availableAt).ifPresent(created::add);
        recordCouponEarning(booking, venueAmount, availableAt).ifPresent(created::add);
        recordListingEarning(booking, venueAmount, availableAt).ifPresent(created::add);
        return created;
    }

    private Optional<ReferralEarning> recordReferralEarning(
            Booking booking, BigDecimal venueAmount, Instant availableAt) {
        User customer = booking.getCustomerUser();
        if (customer == null
                || earningRepository.existsByBooking_IdAndSourceType(
                        booking.getId(), ReferralEarningSource.REFERRAL)) {
            return Optional.empty();
        }
        Optional<ReferralJoin> join = joinRepository.findByReferredUserId(customer.getId());
        if (join.isEmpty()) {
            return Optional.empty();
        }
        User referrer = join.get().getReferrerUser();
        if (referrer.getId().equals(customer.getId())) {
            return Optional.empty();
        }
        // First booking only: an earlier confirmed/completed booking by the
        // friend (with or without an earning row) means this is not it.
        if (bookingRepository.existsByCustomerUser_IdAndIdNotAndStatusIn(
                customer.getId(), booking.getId(), EARNED_STATUSES)) {
            // ...unless that earlier booking was cancelled after earning:
            // cancelled bookings are excluded by the status list above, so
            // reaching here means a real earlier booking exists.
            return Optional.empty();
        }
        boolean alreadyEarned = earningRepository
                .findReferralEarningsBySourceUserId(customer.getId()).stream()
                .anyMatch(earning -> !earning.isCancelled()
                        && !earning.getBooking().getId().equals(booking.getId()));
        if (alreadyEarned) {
            return Optional.empty();
        }
        BigDecimal percent = profileRepository.findByUserId(referrer.getId())
                .map(ReferralProfile::getEarningPercent)
                .orElse(ReferralProfile.DEFAULT_EARNING_PERCENT);
        return Optional.of(saveEarning(booking, referrer, ReferralEarningSource.REFERRAL,
                customer, null, booking.getProperty(), venueAmount, percent, availableAt));
    }

    private Optional<ReferralEarning> recordCouponEarning(
            Booking booking, BigDecimal venueAmount, Instant availableAt) {
        if (earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.CREATOR_COUPON)) {
            return Optional.empty();
        }
        Optional<CouponRedemption> redemption = redemptionRepository.findByBookingId(booking.getId());
        if (redemption.isEmpty()) {
            return Optional.empty();
        }
        CreatorCoupon coupon = redemption.get().getCoupon();
        User creator = resolveUser(coupon.getCreatorUser(), coupon.getCreatorPhone());
        if (creator == null) {
            // Creator has not signed up with that mobile yet; nothing to
            // credit. Admin should link creator_user_id once they join -
            // a later recordBookingEarning call (e.g. on COMPLETED) then
            // picks it up because no row was created here.
            return Optional.empty();
        }
        User customer = booking.getCustomerUser();
        if (customer != null && creator.getId().equals(customer.getId())) {
            return Optional.empty();
        }
        ReferralEarning saved = saveEarning(booking, creator, ReferralEarningSource.CREATOR_COUPON,
                null, coupon, booking.getProperty(), venueAmount,
                coupon.getEarningPercent(), availableAt);
        if (inAppNotificationService != null && saved.getAmount() != null && saved.getAmount().signum() > 0) {
            // STRICT PRIVACY: Promo Partner ALWAYS sees public code title, never originalPropertyName!
            Property property = booking.getProperty();
            String publicLabel = property != null && property.getTitle() != null && !property.getTitle().isBlank()
                    ? property.getTitle()
                    : "a booking";
            String amountText = InAppNotificationService.formatAmount(saved.getAmount());
            inAppNotificationService.notifySafely(
                    creator.getId(),
                    "PROMO_BOOKING_EARNING",
                    "New coupon booking earning",
                    "New booking on \"" + publicLabel + "\" using your coupon " + coupon.getCode()
                            + ". You earned Rs. " + amountText + " (locked until check-out/unlock).",
                    "BOOKING",
                    booking.getId());
        }
        return Optional.of(saved);
    }

    private Optional<ReferralEarning> recordListingEarning(
            Booking booking, BigDecimal venueAmount, Instant availableAt) {
        Property property = booking.getProperty();
        if (property == null
                || earningRepository.existsByBooking_IdAndSourceType(
                        booking.getId(), ReferralEarningSource.LISTING)) {
            return Optional.empty();
        }
        User listingReferrer = resolveUser(
                property.getListingReferrerUser(), property.getListingReferrerPhone());
        if (listingReferrer == null) {
            return Optional.empty();
        }
        User customer = booking.getCustomerUser();
        if (customer != null && listingReferrer.getId().equals(customer.getId())) {
            return Optional.empty();
        }
        ReferralEarning saved = saveEarning(booking, listingReferrer, ReferralEarningSource.LISTING,
                null, null, property, venueAmount, LISTING_PERCENT, availableAt);
        if (inAppNotificationService != null && saved.getAmount() != null && saved.getAmount().signum() > 0) {
            String propLabel = property.getOriginalPropertyName() != null
                    && !property.getOriginalPropertyName().isBlank()
                    ? property.getOriginalPropertyName()
                    : property.getTitle();
            String amountText = InAppNotificationService.formatAmount(saved.getAmount());
            inAppNotificationService.notifySafely(
                    listingReferrer.getId(),
                    "LISTING_BOOKING_EARNING",
                    "New booking earning",
                    "New booking on \"" + propLabel + "\". You earned Rs. "
                            + amountText + " (1% listing commission, locked until check-out/unlock).",
                    "BOOKING",
                    booking.getId());
        }
        return Optional.of(saved);
    }

    private ReferralEarning saveEarning(Booking booking, User earner,
                                        ReferralEarningSource source, User sourceUser,
                                        CreatorCoupon coupon, Property property,
                                        BigDecimal venueAmount, BigDecimal percent,
                                        Instant availableAt) {
        ReferralEarning earning = new ReferralEarning();
        earning.setBooking(booking);
        earning.setEarnerUser(earner);
        earning.setSourceType(source);
        earning.setSourceUser(sourceUser);
        earning.setCoupon(coupon);
        earning.setProperty(property);
        earning.setVenueAmount(venueAmount);
        earning.setPercent(percent);
        earning.setAmount(percentOf(venueAmount, percent));
        earning.setAvailableAt(availableAt);
        return earningRepository.save(earning);
    }

    /** Admin: set limit / unlimited / creator / percent for one user. */
    @Transactional
    public AdminReferralSettingsResponse updateSettings(
            String userId, AdminReferralSettingsRequest request) {
        ReferralProfile profile = profileFor(userId);
        if (request.referralLimit() != null) {
            if (request.referralLimit() < 0) {
                throw new BadRequestException("Referral limit cannot be negative");
            }
            profile.setReferralLimit(request.referralLimit());
        }
        if (request.creator() != null) {
            profile.setCreator(request.creator());
            // Creators are unlimited unless admin explicitly says otherwise.
            if (request.creator() && request.unlimited() == null) {
                profile.setUnlimited(true);
            }
        }
        if (request.unlimited() != null) {
            profile.setUnlimited(request.unlimited());
        }
        if (request.earningPercent() != null) {
            profile.setEarningPercent(validatePercent(request.earningPercent()));
        }
        ReferralProfile saved = profileRepository.save(profile);
        return new AdminReferralSettingsResponse(
                userId, saved.getCode(), saved.getReferralLimit(), saved.isUnlimited(),
                saved.isCreator(), saved.getEarningPercent(),
                joinRepository.countByReferrerUserId(userId));
    }

    /** Admin: create a creator coupon (defaults Rs 1000 / 2%). */
    @Transactional
    public AdminCreatorCouponResponse createCoupon(CreateCreatorCouponRequest request) {
        String code = normalizeCode(request.code());
        if (couponRepository.existsByCode(code)) {
            throw new DuplicateResourceException("Coupon code already exists: " + code);
        }
        CreatorCoupon coupon = new CreatorCoupon();
        coupon.setCode(code);
        coupon.setCreatorName(request.creatorName().trim());
        coupon.setCreatorPhone(normalizePhone(request.creatorPhone()));
        if (request.creatorUserId() != null && !request.creatorUserId().isBlank()) {
            coupon.setCreatorUser(userRepository.findById(request.creatorUserId())
                    .orElseThrow(() -> ResourceNotFoundException.of("User", request.creatorUserId())));
        } else {
            // Link immediately when the creator already has an account.
            coupon.setCreatorUser(userRepository.findByPhone(coupon.getCreatorPhone()).orElse(null));
        }
        if (request.discountAmount() != null) {
            if (request.discountAmount().signum() <= 0) {
                throw new BadRequestException("Discount amount must be more than zero");
            }
            coupon.setDiscountAmount(request.discountAmount().setScale(2, RoundingMode.HALF_UP));
        }
        if (request.userLimit() != null) {
            if (request.userLimit() <= 0) {
                throw new BadRequestException("User limit must be more than zero");
            }
            coupon.setUserLimit(request.userLimit());
        }
        if (request.earningPercent() != null) {
            coupon.setEarningPercent(validatePercent(request.earningPercent()));
        }
        coupon.setActive(true);
        return toAdminCouponResponse(couponRepository.save(coupon));
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminCreatorCouponResponse> listCoupons(Pageable pageable) {
        Page<CreatorCoupon> page = couponRepository.findAllForAdmin(
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return PageResponse.from(page.map(this::toAdminCouponResponse));
    }

    /** Admin: deactivate a coupon. Existing redemptions/earnings stay. */
    @Transactional
    public AdminCreatorCouponResponse deactivateCoupon(String couponId) {
        CreatorCoupon coupon = couponRepository.findById(couponId)
                .orElseThrow(() -> ResourceNotFoundException.of("CreatorCoupon", couponId));
        coupon.setActive(false);
        return toAdminCouponResponse(couponRepository.save(coupon));
    }

    /**
     * Admin: attach/clear a property's listing referrer (1% every booking).
     * Both fields null clears it. A phone matching an existing user links
     * that user; otherwise only the phone is stored until they sign up.
     */
    @Transactional
    public ListingReferrerResponse setListingReferrer(
            String propertyId, SetListingReferrerRequest request) {
        Property property = propertyRepository.findById(propertyId)
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        User user = null;
        String phone = blankToNull(request.phone());
        if (phone != null) {
            phone = normalizePhone(phone);
        }
        if (request.userId() != null && !request.userId().isBlank()) {
            user = userRepository.findById(request.userId())
                    .orElseThrow(() -> ResourceNotFoundException.of("User", request.userId()));
            if (phone == null) {
                phone = user.getPhone() != null ? normalizePhone(user.getPhone()) : null;
            }
        } else if (phone != null) {
            user = userRepository.findByPhone(phone).orElse(null);
        }
        property.setListingReferrerUser(user);
        property.setListingReferrerPhone(phone);
        Property saved = propertyRepository.save(property);
        return new ListingReferrerResponse(
                saved.getId(),
                saved.getListingReferrerUser() != null ? saved.getListingReferrerUser().getId() : null,
                saved.getListingReferrerPhone());
    }

    private AdminCreatorCouponResponse toAdminCouponResponse(CreatorCoupon coupon) {
        return new AdminCreatorCouponResponse(
                coupon.getId(),
                coupon.getCode(),
                coupon.getCreatorUser() != null ? coupon.getCreatorUser().getId() : null,
                coupon.getCreatorName(),
                coupon.getCreatorPhone(),
                coupon.getDiscountAmount(),
                coupon.getUserLimit(),
                redemptionRepository.countByCouponId(coupon.getId()),
                coupon.getEarningPercent(),
                coupon.isActive());
    }

    /** Existing profile, or a new one with a generated unique code. */
    private ReferralProfile profileFor(String userId) {
        Optional<ReferralProfile> existing = profileRepository.findByUserId(userId);
        if (existing.isPresent()) {
            return existing.get();
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        ReferralProfile profile = new ReferralProfile();
        profile.setUser(user);
        profile.setCode(generateUniqueCode());
        return profileRepository.save(profile);
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder code = new StringBuilder("BFV");
            for (int i = 0; i < CODE_LENGTH; i++) {
                code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
            }
            if (!profileRepository.existsByCode(code.toString())) {
                return code.toString();
            }
        }
        throw new IllegalStateException("Could not generate a unique referral code");
    }

    private User resolveUser(User linkedUser, String phone) {
        if (linkedUser != null) {
            return linkedUser;
        }
        if (phone == null || phone.isBlank()) {
            return null;
        }
        return userRepository.findByPhone(normalizePhone(phone)).orElse(null);
    }

    /** Venue amount excluding GST and coupon/discount: amount + discount - GST. */
    static BigDecimal venueAmount(Booking booking) {
        BigDecimal amount = nullToZero(booking.getAmount());
        BigDecimal discount = nullToZero(booking.getDiscountAmount());
        BigDecimal gst = nullToZero(booking.getGstAmount());
        return amount.add(discount).subtract(gst).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Modelled unlock for a new earning row - same rule as the partner
     * locked part (EarningUnlock): later of scheduled check-in + 36
     * hours and scheduled check-out. A Check-out tap opens it
     * immediately, otherwise at booking date + 36 hours.
     */
    static Instant availableAt(Booking booking) {
        return EarningUnlock.modelled(booking);
    }

    static BigDecimal percentOf(BigDecimal base, BigDecimal percent) {
        return base.multiply(percent)
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal validatePercent(BigDecimal percent) {
        if (percent.signum() < 0 || percent.compareTo(new BigDecimal("100")) > 0) {
            throw new BadRequestException("Earning percent must be between 0 and 100");
        }
        return percent.setScale(2, RoundingMode.HALF_UP);
    }

    private String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BadRequestException("Code is required");
        }
        return code.trim().toUpperCase().replace(" ", "");
    }

    /** Last 10 digits, so +91 / 0 prefixes match the stored mobile number. */
    private String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("[^0-9]", "");
        return digits.length() > 10 ? digits.substring(digits.length() - 10) : digits;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BigDecimal nullToZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
