package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.CreateCreatorCouponRequest;
import com.bookfarmvilla.dto.request.SetListingReferrerRequest;
import com.bookfarmvilla.dto.response.AdminCreatorCouponResponse;
import com.bookfarmvilla.dto.response.CouponValidateResponse;
import com.bookfarmvilla.dto.response.ListingReferrerResponse;
import com.bookfarmvilla.dto.response.MobileReferralResponse;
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
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.CouponRedemptionRepository;
import com.bookfarmvilla.repository.CreatorCouponRepository;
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

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MobileReferralServiceTest {

    private static final String REFERRER_ID = "referrer-1";
    private static final String FRIEND_ID = "friend-1";
    private static final String CREATOR_ID = "creator-1";
    private static final Instant NOW = Instant.parse("2026-12-24T00:00:00Z");

    @Mock
    private ReferralProfileRepository profileRepository;
    @Mock
    private ReferralJoinRepository joinRepository;
    @Mock
    private CreatorCouponRepository couponRepository;
    @Mock
    private CouponRedemptionRepository redemptionRepository;
    @Mock
    private ReferralEarningRepository earningRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private PropertyRepository propertyRepository;
    @Mock
    private UserRepository userRepository;

    private MobileReferralService service;

    @BeforeEach
    void setUp() {
        service = new MobileReferralService(profileRepository, joinRepository,
                couponRepository, redemptionRepository, earningRepository,
                bookingRepository, propertyRepository, userRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void referredFriendsFirstBookingVenue10000EarnsReferrer200() {
        Booking booking = booking("booking-1", new BigDecimal("10000"));
        stubNoCouponOrListingEarning(booking);
        when(earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.REFERRAL)).thenReturn(false);
        when(joinRepository.findByReferredUserId(FRIEND_ID)).thenReturn(Optional.of(join()));
        when(bookingRepository.existsByCustomerUser_IdAndIdNotAndStatusIn(
                eq(FRIEND_ID), eq(booking.getId()), anyCollection())).thenReturn(false);
        when(earningRepository.findReferralEarningsBySourceUserId(FRIEND_ID))
                .thenReturn(List.of());
        when(profileRepository.findByUserId(REFERRER_ID))
                .thenReturn(Optional.of(profile(REFERRER_ID, 5, false, false, "2")));
        when(earningRepository.save(any(ReferralEarning.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        List<ReferralEarning> created = service.recordBookingEarning(booking);

        assertEquals(1, created.size());
        ReferralEarning earning = created.get(0);
        assertEquals(ReferralEarningSource.REFERRAL, earning.getSourceType());
        assertEquals(REFERRER_ID, earning.getEarnerUser().getId());
        assertMoney("10000", earning.getVenueAmount());
        assertMoney("2", earning.getPercent());
        assertMoney("200", earning.getAmount());
        // Pending until booking date (30 Dec 2:00 PM IST) + 36 hours =
        // 1 Jan 2:00 AM IST = 31 Dec 20:30 UTC (check-out opens sooner).
        assertEquals(Instant.parse("2026-12-31T20:30:00Z"), earning.getAvailableAt());
        assertFalse(earning.isAvailableAt(NOW));
    }

    @Test
    void referredFriendsSecondBookingEarnsZero() {
        Booking booking = booking("booking-2", new BigDecimal("10000"));
        stubNoCouponOrListingEarning(booking);
        when(earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.REFERRAL)).thenReturn(false);
        when(joinRepository.findByReferredUserId(FRIEND_ID)).thenReturn(Optional.of(join()));
        // An earlier confirmed booking exists, so this is not the first.
        when(bookingRepository.existsByCustomerUser_IdAndIdNotAndStatusIn(
                eq(FRIEND_ID), eq(booking.getId()), anyCollection())).thenReturn(true);

        assertTrue(service.recordBookingEarning(booking).isEmpty());
        verify(earningRepository, never()).save(any());
    }

    @Test
    void recordBookingEarningIsIdempotentPerBookingAndSource() {
        Booking booking = booking("booking-1", new BigDecimal("10000"));
        when(earningRepository.existsByBooking_IdAndSourceType(
                eq(booking.getId()), any(ReferralEarningSource.class))).thenReturn(true);

        assertTrue(service.recordBookingEarning(booking).isEmpty());
        verify(earningRepository, never()).save(any());
    }

    @Test
    void defaultLimit5BlocksSixthReferredPerson() {
        when(profileRepository.findByCode("BFVABC234"))
                .thenReturn(Optional.of(profile(REFERRER_ID, 5, false, false, "2")));
        when(joinRepository.findByReferredUserId(FRIEND_ID)).thenReturn(Optional.empty());
        when(bookingRepository.existsByCustomerUser_IdAndStatusIn(eq(FRIEND_ID), anyCollection()))
                .thenReturn(false);
        when(joinRepository.countByReferrerUserId(REFERRER_ID)).thenReturn(5L);

        assertThrows(BadRequestException.class,
                () -> service.applyCode(FRIEND_ID, "bfvabc234"));
        verify(joinRepository, never()).save(any());
    }

    @Test
    void ownReferralCodeIsBlocked() {
        when(profileRepository.findByCode("BFVABC234"))
                .thenReturn(Optional.of(profile(REFERRER_ID, 5, false, false, "2")));

        assertThrows(BadRequestException.class,
                () -> service.applyCode(REFERRER_ID, "BFVABC234"));
        verify(joinRepository, never()).save(any());
    }

    @Test
    void creatorIsUnlimitedAndEarnsAdminSetPercent() {
        // Creator already has 10 joined people, past the default limit of 5.
        when(profileRepository.findByCode("BFVCREATOR"))
                .thenReturn(Optional.of(profile(CREATOR_ID, 5, true, true, "5")));
        when(joinRepository.findByReferredUserId(FRIEND_ID)).thenReturn(Optional.empty());
        when(bookingRepository.existsByCustomerUser_IdAndStatusIn(eq(FRIEND_ID), anyCollection()))
                .thenReturn(false);
        when(userRepository.findById(FRIEND_ID)).thenReturn(Optional.of(user(FRIEND_ID)));
        when(joinRepository.save(any(ReferralJoin.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertTrue(service.applyCode(FRIEND_ID, "BFVCREATOR").applied());

        // And the creator's first-booking earning is 5% of Rs 10000 = Rs 500.
        Booking booking = booking("booking-1", new BigDecimal("10000"));
        stubNoCouponOrListingEarning(booking);
        when(earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.REFERRAL)).thenReturn(false);
        ReferralJoin creatorJoin = new ReferralJoin();
        creatorJoin.setReferrerUser(user(CREATOR_ID));
        creatorJoin.setReferredUser(user(FRIEND_ID));
        when(joinRepository.findByReferredUserId(FRIEND_ID)).thenReturn(Optional.of(creatorJoin));
        when(bookingRepository.existsByCustomerUser_IdAndIdNotAndStatusIn(
                eq(FRIEND_ID), eq(booking.getId()), anyCollection())).thenReturn(false);
        when(earningRepository.findReferralEarningsBySourceUserId(FRIEND_ID))
                .thenReturn(List.of());
        when(profileRepository.findByUserId(CREATOR_ID))
                .thenReturn(Optional.of(profile(CREATOR_ID, 5, true, true, "5")));
        when(earningRepository.save(any(ReferralEarning.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        List<ReferralEarning> created = service.recordBookingEarning(booking);

        assertEquals(1, created.size());
        assertMoney("5", created.get(0).getPercent());
        assertMoney("500", created.get(0).getAmount());
    }

    @Test
    void couponValidateAcceptsUnusedCouponWithDefault1000Discount() {
        when(couponRepository.findByCode("CREATOR1000")).thenReturn(Optional.of(coupon(100)));
        when(userRepository.findById(FRIEND_ID)).thenReturn(Optional.of(user(FRIEND_ID)));
        when(redemptionRepository.existsByCoupon_IdAndUser_Id("coupon-1", FRIEND_ID))
                .thenReturn(false);
        when(redemptionRepository.countByCouponId("coupon-1")).thenReturn(3L);

        CouponValidateResponse response = service.validateCoupon(FRIEND_ID, "creator1000");

        assertTrue(response.valid());
        assertMoney("1000", response.discountAmount());
    }

    @Test
    void ownCouponIsBlocked() {
        when(couponRepository.findByCode("CREATOR1000")).thenReturn(Optional.of(coupon(100)));

        CouponValidateResponse response = service.validateCoupon(CREATOR_ID, "CREATOR1000");

        assertFalse(response.valid());
        assertTrue(response.message().contains("own coupon"));
    }

    @Test
    void couponIsOneUsePerCustomer() {
        when(couponRepository.findByCode("CREATOR1000")).thenReturn(Optional.of(coupon(100)));
        when(userRepository.findById(FRIEND_ID)).thenReturn(Optional.of(user(FRIEND_ID)));
        when(redemptionRepository.existsByCoupon_IdAndUser_Id("coupon-1", FRIEND_ID))
                .thenReturn(true);

        CouponValidateResponse response = service.validateCoupon(FRIEND_ID, "CREATOR1000");

        assertFalse(response.valid());
        assertTrue(response.message().contains("already used"));
    }

    @Test
    void couponUserLimitBlocksBeyondCap() {
        when(couponRepository.findByCode("CREATOR1000")).thenReturn(Optional.of(coupon(2)));
        when(userRepository.findById(FRIEND_ID)).thenReturn(Optional.of(user(FRIEND_ID)));
        when(redemptionRepository.existsByCoupon_IdAndUser_Id("coupon-1", FRIEND_ID))
                .thenReturn(false);
        when(redemptionRepository.countByCouponId("coupon-1")).thenReturn(2L);

        CouponValidateResponse response = service.validateCoupon(FRIEND_ID, "CREATOR1000");

        assertFalse(response.valid());
        assertTrue(response.message().contains("user limit"));
    }

    @Test
    void creatorCouponDiscountAfterGstDoesNotReduceEarningBase() {
        // Venue Rs 10000, GST Rs 500, coupon Rs 1000 after GST:
        // stored amount = 10000 - 1000 + 500 = 9500, base stays 10000.
        Booking booking = booking("booking-1", new BigDecimal("9500"));
        booking.setDiscountAmount(new BigDecimal("1000"));
        booking.setGstAmount(new BigDecimal("500"));
        when(earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.REFERRAL)).thenReturn(false);
        when(joinRepository.findByReferredUserId(FRIEND_ID)).thenReturn(Optional.empty());
        when(earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.CREATOR_COUPON)).thenReturn(false);
        CouponRedemption redemption = new CouponRedemption();
        redemption.setCoupon(coupon(100));
        redemption.setUser(user(FRIEND_ID));
        redemption.setBooking(booking);
        redemption.setDiscountAmount(new BigDecimal("1000"));
        when(redemptionRepository.findByBookingId(booking.getId()))
                .thenReturn(Optional.of(redemption));
        when(earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.LISTING)).thenReturn(false);
        when(earningRepository.save(any(ReferralEarning.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        List<ReferralEarning> created = service.recordBookingEarning(booking);

        assertEquals(1, created.size());
        assertEquals(ReferralEarningSource.CREATOR_COUPON, created.get(0).getSourceType());
        assertEquals(CREATOR_ID, created.get(0).getEarnerUser().getId());
        assertMoney("10000", created.get(0).getVenueAmount());
        assertMoney("200", created.get(0).getAmount());
    }

    @Test
    void listingReferrerEarns1PercentOnEveryBooking() {
        User listingReferrer = user("listing-1");
        Booking first = booking("booking-1", new BigDecimal("10000"));
        first.setCustomerUser(null);
        first.getProperty().setListingReferrerUser(listingReferrer);
        Booking second = booking("booking-2", new BigDecimal("10000"));
        second.setCustomerUser(null);
        second.getProperty().setListingReferrerUser(listingReferrer);
        when(earningRepository.existsByBooking_IdAndSourceType(
                anyString(), eq(ReferralEarningSource.CREATOR_COUPON))).thenReturn(false);
        when(redemptionRepository.findByBookingId(anyString())).thenReturn(Optional.empty());
        when(earningRepository.existsByBooking_IdAndSourceType(
                anyString(), eq(ReferralEarningSource.LISTING))).thenReturn(false);
        when(earningRepository.save(any(ReferralEarning.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        List<ReferralEarning> firstCreated = service.recordBookingEarning(first);
        List<ReferralEarning> secondCreated = service.recordBookingEarning(second);

        assertEquals(1, firstCreated.size());
        assertEquals(1, secondCreated.size());
        assertMoney("1", firstCreated.get(0).getPercent());
        assertMoney("100", firstCreated.get(0).getAmount());
        assertMoney("100", secondCreated.get(0).getAmount());
        assertEquals("listing-1", secondCreated.get(0).getEarnerUser().getId());
    }

    @Test
    void summaryShowsCodeLimitJoinedAndListingIncomeSeparately() {
        ReferralProfile profile = profile(REFERRER_ID, 5, false, false, "2");
        profile.setCode("BFVABC234");
        when(profileRepository.findByUserId(REFERRER_ID)).thenReturn(Optional.of(profile));
        when(joinRepository.countByReferrerUserId(REFERRER_ID)).thenReturn(3L);
        ReferralEarning referralPending = earning(
                ReferralEarningSource.REFERRAL, "200", BookingStatus.CONFIRMED);
        ReferralEarning listingAvailable = earning(
                ReferralEarningSource.LISTING, "100", BookingStatus.COMPLETED);
        when(earningRepository.findByEarnerUserId(REFERRER_ID))
                .thenReturn(List.of(referralPending, listingAvailable));

        MobileReferralResponse response = service.getMyReferral(REFERRER_ID);

        assertEquals("BFVABC234", response.code());
        assertEquals(5, response.referralLimit());
        assertEquals(3, response.joinedCount());
        assertEquals(2L, response.remainingSlots());
        assertMoney("200", response.pendingAmount());
        assertMoney("100", response.availableAmount());
        assertMoney("300", response.totalEarningAmount());
        assertMoney("0", response.listingPendingAmount());
        assertMoney("100", response.listingAvailableAmount());
        assertMoney("100", response.listingTotalAmount());
    }

    @Test
    void adminCreatesCouponWithDefaultsAndLinksCreatorByPhone() {
        when(couponRepository.existsByCode("CREATOR1000")).thenReturn(false);
        when(userRepository.findByPhone("9876543210"))
                .thenReturn(Optional.of(user(CREATOR_ID)));
        when(couponRepository.save(any(CreatorCoupon.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(redemptionRepository.countByCouponId(any())).thenReturn(0L);

        AdminCreatorCouponResponse response = service.createCoupon(
                new CreateCreatorCouponRequest("creator1000", null, "Creator One",
                        "+91 98765 43210", null, 100, null));

        assertEquals("CREATOR1000", response.code());
        assertEquals(CREATOR_ID, response.creatorUserId());
        assertEquals("9876543210", response.creatorPhone());
        assertMoney("1000", response.discountAmount());
        assertMoney("2", response.earningPercent());
        assertTrue(response.active());
    }

    @Test
    void adminSetsListingReferrerByPhone() {
        Property property = new Property();
        property.setId("property-1");
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(property));
        when(userRepository.findByPhone("9876543210"))
                .thenReturn(Optional.of(user("listing-1")));
        when(propertyRepository.save(any(Property.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ListingReferrerResponse response = service.setListingReferrer(
                "property-1", new SetListingReferrerRequest(null, "+919876543210"));

        assertEquals("listing-1", response.listingReferrerUserId());
        assertEquals("9876543210", response.listingReferrerPhone());
    }

    /** Coupon + listing sources create nothing for this booking. */
    private void stubNoCouponOrListingEarning(Booking booking) {
        when(earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.CREATOR_COUPON)).thenReturn(false);
        when(redemptionRepository.findByBookingId(booking.getId())).thenReturn(Optional.empty());
        when(earningRepository.existsByBooking_IdAndSourceType(
                booking.getId(), ReferralEarningSource.LISTING)).thenReturn(false);
    }

    private void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + actual);
    }

    private User user(String id) {
        User user = new User();
        user.setId(id);
        user.setName("User " + id);
        user.setPhone("9000000001");
        return user;
    }

    private ReferralProfile profile(String userId, int limit, boolean unlimited,
                                    boolean creator, String percent) {
        ReferralProfile profile = new ReferralProfile();
        profile.setId("profile-" + userId);
        profile.setUser(user(userId));
        profile.setCode("BFVABC234");
        profile.setReferralLimit(limit);
        profile.setUnlimited(unlimited);
        profile.setCreator(creator);
        profile.setEarningPercent(new BigDecimal(percent));
        return profile;
    }

    private ReferralJoin join() {
        ReferralJoin join = new ReferralJoin();
        join.setReferrerUser(user(REFERRER_ID));
        join.setReferredUser(user(FRIEND_ID));
        return join;
    }

    private CreatorCoupon coupon(Integer userLimit) {
        CreatorCoupon coupon = new CreatorCoupon();
        coupon.setId("coupon-1");
        coupon.setCode("CREATOR1000");
        coupon.setCreatorUser(user(CREATOR_ID));
        coupon.setCreatorName("Creator One");
        coupon.setCreatorPhone("9876543210");
        coupon.setDiscountAmount(new BigDecimal("1000"));
        coupon.setUserLimit(userLimit);
        coupon.setEarningPercent(new BigDecimal("2"));
        coupon.setActive(true);
        return coupon;
    }

    private Booking booking(String id, BigDecimal amount) {
        Property property = new Property();
        property.setId("property-1");
        property.setTitle("Farm House");
        property.setType(PropertyType.FARMHOUSE);

        Booking booking = new Booking();
        booking.setId(id);
        booking.setBookingNumber("BFV-" + id);
        booking.setCustomerName("Friend One");
        booking.setCustomerUser(user(FRIEND_ID));
        booking.setProperty(property);
        booking.setListingType(PropertyType.FARMHOUSE);
        booking.setBookingDate(LocalDate.of(2026, 12, 20));
        booking.setCheckInDate(LocalDate.of(2026, 12, 30));
        booking.setCheckOutDate(LocalDate.of(2026, 12, 31));
        booking.setAmount(amount);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
        return booking;
    }

    private ReferralEarning earning(ReferralEarningSource source, String amount,
                                    BookingStatus bookingStatus) {
        Booking booking = booking("booking-" + source, new BigDecimal("10000"));
        booking.setStatus(bookingStatus);
        ReferralEarning earning = new ReferralEarning();
        earning.setBooking(booking);
        earning.setEarnerUser(user(REFERRER_ID));
        earning.setSourceType(source);
        earning.setVenueAmount(new BigDecimal("10000"));
        earning.setPercent(new BigDecimal("2"));
        earning.setAmount(new BigDecimal(amount));
        earning.setAvailableAt(Instant.parse("2027-01-01T00:00:00Z"));
        return earning;
    }
}
