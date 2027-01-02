package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.ChangePasswordRequest;
import com.bookfarmvilla.dto.request.ContentCreatorRequest;
import com.bookfarmvilla.dto.request.PublicCouponValidateRequest;
import com.bookfarmvilla.dto.response.AuthResponse;
import com.bookfarmvilla.dto.response.ContentCreatorTempPasswordResponse;
import com.bookfarmvilla.dto.response.PromoPartnerBookingHistoryResponse;
import com.bookfarmvilla.dto.response.PublicCouponValidateResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.CouponRedemption;
import com.bookfarmvilla.entity.CreatorCoupon;
import com.bookfarmvilla.entity.PricingSettings;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.CouponRedemptionRepository;
import com.bookfarmvilla.repository.CreatorCouponRepository;
import com.bookfarmvilla.repository.PartnerEarningRepository;
import com.bookfarmvilla.repository.PayoutRequestRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.ReferralJoinRepository;
import com.bookfarmvilla.repository.ReferralProfileRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PromoPartnerServiceTest {

    @Mock private CreatorCouponRepository couponRepository;
    @Mock private CouponRedemptionRepository redemptionRepository;
    @Mock private ReferralEarningRepository referralEarningRepository;
    @Mock private PartnerEarningRepository partnerEarningRepository;
    @Mock private PayoutRequestRepository payoutRequestRepository;
    @Mock private PropertyRepository propertyRepository;
    @Mock private UserRepository userRepository;
    @Mock private PeakPricingService peakPricingService;
    @Mock private ReferralProfileRepository referralProfileRepository;
    @Mock private ReferralJoinRepository referralJoinRepository;
    @Mock private BookingRepository bookingRepository;

    private PasswordEncoder passwordEncoder;
    private Clock clock;
    private PromoPartnerService service;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        clock = Clock.fixed(Instant.parse("2027-01-02T10:00:00Z"), ZoneOffset.UTC);
        service = new PromoPartnerService(
                couponRepository,
                redemptionRepository,
                referralEarningRepository,
                partnerEarningRepository,
                payoutRequestRepository,
                propertyRepository,
                userRepository,
                peakPricingService,
                passwordEncoder,
                clock,
                12);
    }

    private void stubDefaultPricing() {
        PricingSettings settings = new PricingSettings();
        settings.setAdvancePercentage(new BigDecimal("30.00"));
        settings.setAdvanceRounding(new BigDecimal("100.00"));
        when(peakPricingService.getOrDefaultSettings()).thenReturn(settings);
        when(peakPricingService.calculateAdvanceAmount(any(), any(), any()))
                .thenAnswer(inv -> {
                    BigDecimal total = inv.getArgument(0);
                    return total.multiply(new BigDecimal("0.30"))
                            .divide(new BigDecimal("100"), 0, java.math.RoundingMode.HALF_UP)
                            .multiply(new BigDecimal("100"));
                });
    }

    private CreatorCoupon sampleCoupon() {
        User creator = new User();
        creator.setId("creator-1");
        creator.setName("Rohit Creator");
        creator.setEmail("rohit@creator.test");
        creator.setPhone("9876543210");
        creator.setRole(Role.PROMO_PARTNER);
        creator.setPromoPartnerEnabled(true);

        CreatorCoupon coupon = new CreatorCoupon();
        coupon.setId("coupon-1");
        coupon.setCode("ROHIT1000");
        coupon.setCreatorUser(creator);
        coupon.setCreatorName("Rohit Creator");
        coupon.setCreatorPhone("9876543210");
        coupon.setCreatorEmail("rohit@creator.test");
        coupon.setDiscountAmount(new BigDecimal("1000.00"));
        coupon.setEarningPercent(new BigDecimal("2.00"));
        coupon.setUserLimit(5);
        coupon.setActive(true);
        return coupon;
    }

    @Test
    void validCouponApplies1000DiscountAfterGst() {
        stubDefaultPricing();
        when(couponRepository.findByCode("ROHIT1000")).thenReturn(Optional.of(sampleCoupon()));
        when(redemptionRepository.countByCouponId("coupon-1")).thenReturn(0L);

        PublicCouponValidateResponse res = service.validatePublicCoupon(
                new PublicCouponValidateRequest(
                        "rohit1000", null, null, null, null,
                        new BigDecimal("50000"), new BigDecimal("9000"),
                        "9123456789", "guest@example.com"));

        assertTrue(res.valid());
        assertEquals(0, res.discountAmount().compareTo(new BigDecimal("1000")));
        assertEquals(0, res.totalBeforeDiscount().compareTo(new BigDecimal("59000")));
        assertEquals(0, res.totalAfterDiscount().compareTo(new BigDecimal("58000")));
    }

    @Test
    void invalidInactiveAndLimitReachedCouponsReturnZeroDiscount() {
        stubDefaultPricing();
        when(couponRepository.findByCode("NOPE")).thenReturn(Optional.empty());
        var invalid = service.validatePublicCoupon(
                new PublicCouponValidateRequest("NOPE", null, null, null, null,
                        new BigDecimal("50000"), BigDecimal.ZERO, "9123456789", null));
        assertFalse(invalid.valid());
        assertEquals(0, invalid.discountAmount().compareTo(BigDecimal.ZERO));

        CreatorCoupon inactive = sampleCoupon();
        inactive.setActive(false);
        when(couponRepository.findByCode("ROHIT1000")).thenReturn(Optional.of(inactive));
        var inactiveRes = service.validatePublicCoupon(
                new PublicCouponValidateRequest("ROHIT1000", null, null, null, null,
                        new BigDecimal("50000"), BigDecimal.ZERO, "9123456789", null));
        assertFalse(inactiveRes.valid());
        assertEquals(0, inactiveRes.discountAmount().compareTo(BigDecimal.ZERO));

        CreatorCoupon exhausted = sampleCoupon();
        exhausted.setUserLimit(2);
        when(couponRepository.findByCode("ROHIT1000")).thenReturn(Optional.of(exhausted));
        when(redemptionRepository.countByCouponId("coupon-1")).thenReturn(2L);
        var limitRes = service.validatePublicCoupon(
                new PublicCouponValidateRequest("ROHIT1000", null, null, null, null,
                        new BigDecimal("50000"), BigDecimal.ZERO, "9123456789", null));
        assertFalse(limitRes.valid());
        assertEquals(0, limitRes.discountAmount().compareTo(BigDecimal.ZERO));
    }

    @Test
    void customerCannotUseSameCouponTwiceAndCreatorCannotUseOwnCoupon() {
        stubDefaultPricing();
        when(couponRepository.findByCode("ROHIT1000")).thenReturn(Optional.of(sampleCoupon()));
        when(redemptionRepository.countByCouponId("coupon-1")).thenReturn(1L);

        // Self-use blocked by mobile
        var selfPhone = service.validatePublicCoupon(
                new PublicCouponValidateRequest("ROHIT1000", null, null, null, null,
                        new BigDecimal("50000"), BigDecimal.ZERO, "+91 9876543210", "other@test.com"));
        assertFalse(selfPhone.valid());
        assertTrue(selfPhone.message().toLowerCase().contains("own coupon"));

        // Self-use blocked by email
        var selfEmail = service.validatePublicCoupon(
                new PublicCouponValidateRequest("ROHIT1000", null, null, null, null,
                        new BigDecimal("50000"), BigDecimal.ZERO, "9999988888", "ROHIT@creator.test"));
        assertFalse(selfEmail.valid());
        assertTrue(selfEmail.message().toLowerCase().contains("own coupon"));

        // Repeat use blocked by phone
        when(redemptionRepository.existsByCoupon_IdAndCustomerPhone("coupon-1", "9123456789"))
                .thenReturn(true);
        var repeat = service.validatePublicCoupon(
                new PublicCouponValidateRequest("ROHIT1000", null, null, null, null,
                        new BigDecimal("50000"), BigDecimal.ZERO, "9123456789", "guest@test.com"));
        assertFalse(repeat.valid());
        assertTrue(repeat.message().toLowerCase().contains("already used"));
    }

    @Test
    void autoDeactivatesCouponWhenLimitReached() {
        CreatorCoupon coupon = sampleCoupon();
        coupon.setUserLimit(1);
        User guest = new User();
        guest.setId("guest-1");
        Booking booking = new Booking();
        booking.setId("b-1");

        when(redemptionRepository.save(any(CouponRedemption.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(redemptionRepository.countByCouponId("coupon-1")).thenReturn(1L);

        service.recordBookingRedemption(coupon, booking, guest, "9123456789", "g@test.com",
                new BigDecimal("1000"));

        assertFalse(coupon.isActive());
    }

    @Test
    void creatorEarningIs2PercentOfVenueExcludingGstAndNothingOnCancelledOrUnpaid() {
        MobileReferralService referralService = new MobileReferralService(
                referralProfileRepository, referralJoinRepository, couponRepository,
                redemptionRepository, referralEarningRepository, bookingRepository,
                propertyRepository, userRepository, clock);

        CreatorCoupon coupon = sampleCoupon();
        Property property = new Property();
        property.setId("p-1");
        property.setTitle("Farmhouse 777");
        property.setOriginalPropertyName("SECRET VILLA");

        // Venue = 50000, GST = 9000, Discount = 1000 -> Booking amount = 58000
        Booking paidBooking = new Booking();
        paidBooking.setId("b-paid");
        paidBooking.setProperty(property);
        paidBooking.setStatus(BookingStatus.CONFIRMED);
        paidBooking.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
        paidBooking.setAmount(new BigDecimal("58000.00"));
        paidBooking.setGstAmount(new BigDecimal("9000.00"));
        paidBooking.setDiscountAmount(new BigDecimal("1000.00"));
        paidBooking.setCheckInDate(LocalDate.of(2027, 1, 10));

        CouponRedemption redemption = new CouponRedemption();
        redemption.setCoupon(coupon);
        redemption.setBooking(paidBooking);
        redemption.setDiscountAmount(new BigDecimal("1000.00"));

        when(redemptionRepository.findByBookingId("b-paid")).thenReturn(Optional.of(redemption));
        when(referralEarningRepository.save(any(ReferralEarning.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        List<ReferralEarning> created = referralService.recordBookingEarning(paidBooking);

        assertEquals(1, created.size());
        assertEquals(ReferralEarningSource.CREATOR_COUPON, created.get(0).getSourceType());
        assertEquals(0, created.get(0).getVenueAmount().compareTo(new BigDecimal("50000.00")));
        assertEquals(0, created.get(0).getAmount().compareTo(new BigDecimal("1000.00")));

        // Cancelled & unpaid earn nothing
        Booking unpaid = new Booking();
        unpaid.setId("b-unpaid");
        unpaid.setStatus(BookingStatus.PENDING);
        unpaid.setPaymentStatus(PaymentStatus.UNPAID);
        assertTrue(referralService.recordBookingEarning(unpaid).isEmpty());

        Booking cancelled = new Booking();
        cancelled.setId("b-cancel");
        cancelled.setStatus(BookingStatus.CANCELLED);
        cancelled.setPaymentStatus(PaymentStatus.REFUNDED);
        assertTrue(referralService.recordBookingEarning(cancelled).isEmpty());
    }

    @Test
    void usedCouponBlocksChangingCodeMobileAndEmail() {
        CreatorCoupon coupon = sampleCoupon();
        when(couponRepository.findByIdWithCreator("coupon-1")).thenReturn(Optional.of(coupon));
        when(redemptionRepository.countByCouponId("coupon-1")).thenReturn(1L);

        assertThrows(BadRequestException.class, () -> service.updateCreator(
                "coupon-1",
                new ContentCreatorRequest(null, null, null, null, null, "NEWCODE", null, null, null, null, null),
                "admin-1"));
        assertThrows(BadRequestException.class, () -> service.updateCreator(
                "coupon-1",
                new ContentCreatorRequest(null, "9999900000", null, null, null, null, null, null, null, null, null),
                "admin-1"));
        assertThrows(BadRequestException.class, () -> service.updateCreator(
                "coupon-1",
                new ContentCreatorRequest(null, null, "other@test.com", null, null, null, null, null, null, null, null),
                "admin-1"));
    }

    @Test
    void issueTempPasswordAndChangePasswordEnforceSecurityRules() {
        CreatorCoupon coupon = sampleCoupon();
        User creator = coupon.getCreatorUser();
        User admin = new User();
        admin.setId("admin-1");
        admin.setName("Super Admin");

        when(couponRepository.findByIdWithCreator("coupon-1")).thenReturn(Optional.of(coupon));
        when(userRepository.findById("admin-1")).thenReturn(Optional.of(admin));
        when(userRepository.findById("creator-1")).thenReturn(Optional.of(creator));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        ContentCreatorTempPasswordResponse issued = service.issueTemporaryPassword("coupon-1", "admin-1");
        assertTrue(issued.mustChangePassword());
        assertTrue(creator.isMustChangePassword());
        assertEquals("admin-1", creator.getTempPasswordIssuedByUserId());
        assertNotNull(creator.getTempPasswordExpiresAt());
        assertTrue(passwordEncoder.matches(issued.tempPassword(), creator.getPasswordHash()));

        // Wrong current password fails
        assertThrows(BadRequestException.class, () -> service.changePassword(
                "creator-1", new ChangePasswordRequest("WrongPass123", "NewStrongPass9")));

        // Too short fails
        assertThrows(BadRequestException.class, () -> service.changePassword(
                "creator-1", new ChangePasswordRequest(issued.tempPassword(), "short")));

        // Same password fails
        assertThrows(BadRequestException.class, () -> service.changePassword(
                "creator-1", new ChangePasswordRequest(issued.tempPassword(), issued.tempPassword())));

        // Valid change clears mustChangePassword
        var changed = service.changePassword(
                "creator-1", new ChangePasswordRequest(issued.tempPassword(), "NewStrongPass9"));
        assertEquals(false, changed.get("mustChangePassword"));
        assertFalse(creator.isMustChangePassword());
        assertTrue(passwordEncoder.matches("NewStrongPass9", creator.getPasswordHash()));
    }

    @Test
    void bookingHistoryHidesOriginalPropertyNameAndScopesToOwnCoupon() {
        CreatorCoupon coupon = sampleCoupon();
        User creator = coupon.getCreatorUser();

        Property prop = new Property();
        prop.setId("p-1");
        prop.setTitle("Farmhouse 202");
        prop.setOriginalPropertyName("SECRET PALACE");

        Booking booking = new Booking();
        booking.setId("b-1");
        booking.setProperty(prop);
        booking.setBookingDate(LocalDate.of(2027, 1, 1));
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
        booking.setAmount(new BigDecimal("49000.00"));
        booking.setDiscountAmount(new BigDecimal("1000.00"));
        booking.setGstAmount(BigDecimal.ZERO);

        CouponRedemption redemption = new CouponRedemption();
        redemption.setCoupon(coupon);
        redemption.setBooking(booking);
        redemption.setDiscountAmount(new BigDecimal("1000.00"));

        ReferralEarning earning = new ReferralEarning();
        earning.setBooking(booking);
        earning.setVenueAmount(new BigDecimal("50000.00"));
        earning.setAmount(new BigDecimal("1000.00"));
        earning.setSourceType(ReferralEarningSource.CREATOR_COUPON);
        earning.setAvailableAt(Instant.now(clock).plusSeconds(86400));

        when(userRepository.findById("creator-1")).thenReturn(Optional.of(creator));
        when(couponRepository.findByCreatorUser_Id("creator-1")).thenReturn(Optional.of(coupon));
        when(referralEarningRepository.findByEarnerUserIdAndSourceType("creator-1", ReferralEarningSource.CREATOR_COUPON))
                .thenReturn(List.of(earning));
        when(payoutRequestRepository.findByUserId("creator-1")).thenReturn(List.of());
        when(redemptionRepository.findByCouponIdWithBookingAndProperty("coupon-1"))
                .thenReturn(List.of(redemption));

        List<PromoPartnerBookingHistoryResponse> history = service.getBookingHistory("creator-1");
        assertEquals(1, history.size());
        assertEquals("Farmhouse 202", history.get(0).propertyName());
        assertEquals("Locked", history.get(0).status());

        // Non-promo user cannot access promo partner data
        User other = new User();
        other.setId("other-user");
        other.setRole(Role.GUEST);
        other.setPromoPartnerEnabled(false);
        when(userRepository.findById("other-user")).thenReturn(Optional.of(other));
        assertThrows(BadRequestException.class, () -> service.getBookingHistory("other-user"));
    }

    @Test
    void authResponseRolesIncludesBothForDualRoleUsers() {
        assertEquals(List.of("PROMO_PARTNER"), AuthResponse.resolveRoles(Role.PROMO_PARTNER, true));
        assertEquals(List.of("LISTING_PARTNER"), AuthResponse.resolveRoles(Role.LISTING_PARTNER, false));
        assertEquals(List.of("LISTING_PARTNER", "PROMO_PARTNER"),
                AuthResponse.resolveRoles(Role.LISTING_PARTNER, true));
    }
}
