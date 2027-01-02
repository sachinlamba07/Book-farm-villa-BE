package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.CreatePayoutRequest;
import com.bookfarmvilla.dto.request.PayoutDetailsRequest;
import com.bookfarmvilla.dto.response.AdminPayoutResponse;
import com.bookfarmvilla.dto.response.PartnerEarningsResponse;
import com.bookfarmvilla.dto.response.PartnerPayoutResponse;
import com.bookfarmvilla.dto.response.PayoutDetailsResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.PartnerEarning;
import com.bookfarmvilla.entity.PayoutDetails;
import com.bookfarmvilla.entity.PayoutRequest;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PayoutMethod;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.entity.enums.PayoutStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.PartnerEarningRepository;
import com.bookfarmvilla.repository.PayoutDetailsRepository;
import com.bookfarmvilla.repository.PayoutRequestRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PartnerMoneyServiceTest {

    private static final String PARTNER_ID = "partner-1";
    private static final String ADMIN_ID = "admin-1";
    // 2026-12-24: withdrawal share of the test booking is open, locked part is not.
    private static final Instant NOW = Instant.parse("2026-12-24T00:00:00Z");

    @Mock
    private PartnerEarningRepository earningRepository;
    @Mock
    private PayoutRequestRepository payoutRepository;
    @Mock
    private PayoutDetailsRepository payoutDetailsRepository;
    @Mock
    private ReferralEarningRepository referralEarningRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PushNotificationService pushNotificationService;

    private PartnerMoneyService service;

    @BeforeEach
    void setUp() {
        service = new PartnerMoneyService(earningRepository, payoutRepository,
                payoutDetailsRepository, referralEarningRepository, userRepository,
                Clock.fixed(NOW, ZoneOffset.UTC), pushNotificationService);
    }

    @Test
    void venue10000Splits2000Withdrawal1000Commission1000Locked() {
        Booking booking = booking(new BigDecimal("10000"));
        when(earningRepository.findByBookingId(booking.getId())).thenReturn(Optional.empty());
        when(earningRepository.save(any(PartnerEarning.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PartnerEarning earning = service.createForBooking(booking).orElseThrow();

        assertMoney("10000", earning.getVenueAmount());
        assertMoney("2000", earning.getWithdrawalShareAmount());
        assertMoney("1000", earning.getCommissionAmount());
        assertMoney("1000", earning.getLockedAmount());
        assertEquals(PARTNER_ID, earning.getPartnerUser().getId());
        // Check-in 2026-12-30, minus 7 days, 2:00 PM IST = 08:30 UTC.
        assertEquals(Instant.parse("2026-12-23T08:30:00Z"), earning.getWithdrawalOpensAt());
        // Locked opens booking date (30 Dec 2:00 PM IST) + 36 hours =
        // 1 Jan 2:00 AM IST, later than check-out 31 Dec 11:00 AM IST.
        assertEquals(Instant.parse("2026-12-31T20:30:00Z"), earning.getLockedOpensAt());
    }

    @Test
    void venue50000Splits10000Withdrawal5000Commission5000Locked() {
        Booking booking = booking(new BigDecimal("50000"));
        when(earningRepository.findByBookingId(booking.getId())).thenReturn(Optional.empty());
        when(earningRepository.save(any(PartnerEarning.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PartnerEarning earning = service.createForBooking(booking).orElseThrow();

        assertMoney("50000", earning.getVenueAmount());
        assertMoney("10000", earning.getWithdrawalShareAmount());
        assertMoney("5000", earning.getCommissionAmount());
        assertMoney("5000", earning.getLockedAmount());
    }

    @Test
    void venueAmountExcludesGstAndCouponDiscount() {
        // amount = venue - discount + GST = 10500 - 1000 + 500 = 10000,
        // so the split base must be the 10500 venue amount.
        Booking booking = booking(new BigDecimal("10000"));
        booking.setDiscountAmount(new BigDecimal("1000"));
        booking.setGstAmount(new BigDecimal("500"));
        when(earningRepository.findByBookingId(booking.getId())).thenReturn(Optional.empty());
        when(earningRepository.save(any(PartnerEarning.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PartnerEarning earning = service.createForBooking(booking).orElseThrow();

        assertMoney("10500", earning.getVenueAmount());
        assertMoney("2100", earning.getWithdrawalShareAmount());
        assertMoney("1050", earning.getCommissionAmount());
        assertMoney("1050", earning.getLockedAmount());
    }

    @Test
    void createForBookingIsIdempotentPerBooking() {
        Booking booking = booking(new BigDecimal("10000"));
        PartnerEarning existing = earning();
        when(earningRepository.findByBookingId(booking.getId())).thenReturn(Optional.of(existing));

        Optional<PartnerEarning> result = service.createForBooking(booking);

        assertTrue(result.isPresent());
        assertSame(existing, result.get());
        verify(earningRepository, never()).save(any());
    }

    @Test
    void createForBookingWithoutAssignedOwnerIsNoOp() {
        Booking booking = booking(new BigDecimal("10000"));
        booking.getProperty().setOwnerUser(null);
        when(earningRepository.findByBookingId(booking.getId())).thenReturn(Optional.empty());

        assertTrue(service.createForBooking(booking).isEmpty());
        verify(earningRepository, never()).save(any());
    }

    @Test
    void summaryShowsAvailableLockedPaidAndPending() {
        Pageable pageable = PageRequest.of(0, 20);
        PartnerEarning earning = earning();
        when(earningRepository.findByPartnerUserId(PARTNER_ID)).thenReturn(List.of(earning));
        when(earningRepository.findByPartnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(earning), pageable, 1));
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of(
                payout(PayoutStatus.PAID, "500"),
                payout(PayoutStatus.REQUESTED, "300"),
                payout(PayoutStatus.FAILED, "999")));

        PartnerEarningsResponse response = service.getEarnings(PARTNER_ID, pageable);

        // Unlocked withdrawal 2000 - paid 500 - pending 300; failed 999 deducts nothing.
        assertMoney("1200", response.availableBalance());
        assertMoney("1000", response.lockedBalance());
        assertMoney("500", response.paidOutAmount());
        assertMoney("300", response.pendingPayoutAmount());
        assertMoney("3000", response.totalEarningAmount());
        assertMoney("1000", response.totalCommissionAmount());
        assertEquals(1, response.earnings().totalElements());
        assertTrue(response.earnings().content().get(0).withdrawalAvailable());
    }

    @Test
    void oldLockedRowOpensAfterBookingDayEvenWithOldStoredTime() {
        // Regression (Nitin screenshot, 28 Dec): Money History said the
        // locked share was Available, but the summary still counted it
        // as Locked (old stored check-out + 12h time) and it could not
        // be withdrawn. Booking 22 -> 23 Dec, stored locked time
        // 23 Dec 11:00 PM IST; at NOW (24 Dec) all of it is available.
        Pageable pageable = PageRequest.of(0, 20);
        PartnerEarning earning = earning();
        earning.getBooking().setCheckInDate(LocalDate.of(2026, 12, 22));
        earning.getBooking().setCheckOutDate(LocalDate.of(2026, 12, 23));
        earning.setWithdrawalOpensAt(Instant.parse("2026-12-15T08:30:00Z"));
        earning.setLockedOpensAt(Instant.parse("2026-12-23T17:30:00Z"));
        when(earningRepository.findByPartnerUserId(PARTNER_ID)).thenReturn(List.of(earning));
        when(earningRepository.findByPartnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(earning), pageable, 1));
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of());

        PartnerEarningsResponse response = service.getEarnings(PARTNER_ID, pageable);

        assertMoney("3000", response.availableBalance());
        assertMoney("0", response.lockedBalance());
        assertTrue(response.earnings().content().get(0).lockedAvailable());
    }

    @Test
    void payoutRequestWithinAvailableBalanceSnapshotsMaskedDetails() {
        when(userRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner()));
        when(payoutDetailsRepository.findByUserId(PARTNER_ID)).thenReturn(Optional.of(bankDetails()));
        when(referralEarningRepository.findByEarnerUserId(PARTNER_ID))
                .thenReturn(List.of(unlockedReferral(ReferralEarningSource.LISTING, "2000")));
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of());
        when(payoutRepository.save(any(PayoutRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PartnerPayoutResponse response = service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("1500"), "LISTING"));

        assertMoney("1500", response.amount());
        assertEquals(PayoutStatus.REQUESTED, response.status());
        assertEquals(PayoutSource.LISTING, response.source());
        assertEquals("****9012", response.maskedAccountNumber());
        ArgumentCaptor<PayoutRequest> captor = ArgumentCaptor.forClass(PayoutRequest.class);
        verify(payoutRepository).save(captor.capture());
        assertEquals(PayoutSource.LISTING, captor.getValue().getSource());
        assertEquals("123456789012", captor.getValue().getAccountNumber());
        assertEquals("HDFC0001234", captor.getValue().getIfsc());
    }

    @Test
    void payoutOverdrawIsRejected() {
        when(userRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner()));
        when(payoutDetailsRepository.findByUserId(PARTNER_ID)).thenReturn(Optional.of(bankDetails()));
        when(referralEarningRepository.findByEarnerUserId(PARTNER_ID))
                .thenReturn(List.of(unlockedReferral(ReferralEarningSource.LISTING, "2000")));
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of());

        assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("2000.01"), "LISTING")));
        verify(payoutRepository, never()).save(any());
    }

    @Test
    void payoutWithoutSavedDetailsIsRejected() {
        when(userRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner()));
        when(payoutDetailsRepository.findByUserId(PARTNER_ID)).thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("100"), "LISTING")));
        verify(payoutRepository, never()).save(any());
    }

    @Test
    void payoutWithMissingOrInvalidSourceIsRejectedWithoutSaving() {
        assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("100"), null)));
        assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("100"), "   ")));
        assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("100"), "OWNER")));
        verify(payoutRepository, never()).save(any());
    }

    @Test
    void promoAndListingBalancesRemainStrictlyIsolatedForDualRoleUser() {
        ReferralEarning listing = unlockedReferral(ReferralEarningSource.LISTING, "500");
        ReferralEarning promo = unlockedReferral(ReferralEarningSource.CREATOR_COUPON, "1000");

        when(userRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner()));
        when(payoutDetailsRepository.findByUserId(PARTNER_ID)).thenReturn(Optional.of(bankDetails()));
        when(referralEarningRepository.findByEarnerUserId(PARTNER_ID))
                .thenReturn(List.of(listing, promo));

        // Existing PROMO payout of 400 leaves PROMO=600 and LISTING untouched at 500
        PayoutRequest existingPromo = payoutRequest(PayoutStatus.PAID, PayoutSource.PROMO, "400");
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of(existingPromo));
        when(payoutRepository.save(any(PayoutRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Cannot borrow PROMO funds for a LISTING payout
        assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("500.01"), "LISTING")));
        // Cannot borrow LISTING funds for a PROMO payout
        assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("600.01"), "PROMO")));

        // Valid PROMO payout saves source=PROMO
        PartnerPayoutResponse promoResp = service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("600"), "PROMO"));
        assertEquals(PayoutSource.PROMO, promoResp.source());
        assertMoney("600", promoResp.amount());

        // LISTING balance is still strictly 500 (never reduced by PROMO payouts)
        assertMoney("500", service.availableForSource(PARTNER_ID, PayoutSource.LISTING, NOW));
    }

    @Test
    void listingPayoutIncludesPartnerModeOwnerEarningsWithoutTouchingPromo() {
        PartnerEarning ownerEarning = new PartnerEarning();
        ownerEarning.setBooking(booking(new BigDecimal("500")));
        ownerEarning.setWithdrawalShareAmount(new BigDecimal("100"));
        ownerEarning.setLockedAmount(new BigDecimal("50"));
        ownerEarning.setWithdrawalOpensAt(NOW.minusSeconds(3600)); // unlocked
        ownerEarning.setLockedOpensAt(NOW.plusSeconds(86400));     // still locked

        ReferralEarning listing = unlockedReferral(ReferralEarningSource.LISTING, "100");
        ReferralEarning promo = unlockedReferral(ReferralEarningSource.CREATOR_COUPON, "500");

        when(userRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner()));
        when(payoutDetailsRepository.findByUserId(PARTNER_ID)).thenReturn(Optional.of(bankDetails()));
        when(earningRepository.findByPartnerUserId(PARTNER_ID)).thenReturn(List.of(ownerEarning));
        when(referralEarningRepository.findByEarnerUserId(PARTNER_ID))
                .thenReturn(List.of(listing, promo));
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of());
        when(payoutRepository.save(any(PayoutRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // 100 owner withdrawal + 100 listing 1% = 200; PROMO 500 stays untouched
        assertMoney("200", service.availableForSource(PARTNER_ID, PayoutSource.LISTING, NOW));
        assertMoney("500", service.availableForSource(PARTNER_ID, PayoutSource.PROMO, NOW));

        // Cannot overdraw into PROMO
        assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("200.01"), "LISTING")));

        PartnerPayoutResponse resp = service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("200"), "LISTING"));
        assertEquals(PayoutSource.LISTING, resp.source());
        assertMoney("200", resp.amount());
    }

    @Test
    void legacyNullSourcePayoutCountsAsListingInAppAndBalanceButRemainsNullInAdmin() {
        Pageable pageable = PageRequest.of(0, 50);
        ReferralEarning listing = unlockedReferral(ReferralEarningSource.LISTING, "300");
        PayoutRequest legacy = payoutRequest(PayoutStatus.REQUESTED, null, "100");
        PayoutRequest promoPayout = payoutRequest(PayoutStatus.PAID, PayoutSource.PROMO, "500");

        when(referralEarningRepository.findByEarnerUserId(PARTNER_ID)).thenReturn(List.of(listing));
        when(earningRepository.findByPartnerUserId(PARTNER_ID)).thenReturn(List.of());
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of(legacy, promoPayout));
        when(payoutRepository.findByUserIdForListing(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(legacy)));
        when(payoutRepository.findAllForAdmin(pageable))
                .thenReturn(new PageImpl<>(List.of(legacy)));

        // Legacy null-source payout deducts from LISTING (300 - 100 = 200); PROMO payout ignored
        assertMoney("200", service.availableForSource(PARTNER_ID, PayoutSource.LISTING, NOW));

        // App payout history shows legacy payout with source=LISTING (never null)
        var partnerListingHistory = service.listOwnPayouts(PARTNER_ID, PayoutSource.LISTING, pageable);
        assertEquals(1, partnerListingHistory.content().size());
        assertEquals(PayoutSource.LISTING, partnerListingHistory.content().get(0).source());

        // Admin queue preserves null so UI shows "Source not recorded"
        var adminHistory = service.listPayoutsForAdmin(null, null, pageable);
        assertEquals(1, adminHistory.content().size());
        assertEquals(null, adminHistory.content().get(0).source());

        // Overdraw error message matches exact listingAvailableAmount
        when(userRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner()));
        when(payoutDetailsRepository.findByUserId(PARTNER_ID)).thenReturn(Optional.of(bankDetails()));
        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.requestPayout(
                PARTNER_ID, new CreatePayoutRequest(new BigDecimal("250"), "LISTING")));
        assertTrue(ex.getMessage().contains("200.00"));
    }

    @Test
    void adminAndPartnerFiltersSupportSourceAndPreserveLegacyNullSource() {
        Pageable pageable = PageRequest.of(0, 20);
        PayoutRequest legacy = payoutRequest(PayoutStatus.REQUESTED, null, "300");
        PayoutRequest promoReq = payoutRequest(PayoutStatus.REQUESTED, PayoutSource.PROMO, "500");

        when(payoutRepository.findByStatusAndSourceForAdmin(
                PayoutStatus.REQUESTED, PayoutSource.PROMO, pageable))
                .thenReturn(new PageImpl<>(List.of(promoReq)));
        when(payoutRepository.findAllForAdmin(pageable))
                .thenReturn(new PageImpl<>(List.of(legacy, promoReq)));
        when(payoutRepository.findByUserIdAndSource(PARTNER_ID, PayoutSource.PROMO, pageable))
                .thenReturn(new PageImpl<>(List.of(promoReq)));

        var adminFiltered = service.listPayoutsForAdmin(PayoutStatus.REQUESTED, PayoutSource.PROMO, pageable);
        assertEquals(1, adminFiltered.content().size());
        assertEquals(PayoutSource.PROMO, adminFiltered.content().get(0).source());

        var adminAll = service.listPayoutsForAdmin(null, null, pageable);
        assertEquals(2, adminAll.content().size());
        assertEquals(null, adminAll.content().get(0).source());
        assertEquals(PayoutSource.PROMO, adminAll.content().get(1).source());

        var partnerFiltered = service.listOwnPayouts(PARTNER_ID, PayoutSource.PROMO, pageable);
        assertEquals(1, partnerFiltered.content().size());
        assertEquals(PayoutSource.PROMO, partnerFiltered.content().get(0).source());
    }

    private ReferralEarning unlockedReferral(ReferralEarningSource sourceType, String amount) {
        Booking b = new Booking();
        b.setId("b-" + sourceType.name());
        b.setStatus(BookingStatus.COMPLETED);
        b.setPaymentStatus(PaymentStatus.PAID);
        b.setPartnerCheckoutAt(NOW.minusSeconds(3600));
        ReferralEarning earning = new ReferralEarning();
        earning.setBooking(b);
        earning.setSourceType(sourceType);
        earning.setAmount(new BigDecimal(amount));
        earning.setAvailableAt(NOW.minusSeconds(3600));
        return earning;
    }

    private PayoutRequest payoutRequest(PayoutStatus status, PayoutSource source, String amount) {
        PayoutRequest payout = new PayoutRequest();
        payout.setId("po-" + status.name() + "-" + (source == null ? "LEGACY" : source.name()));
        payout.setUser(partner());
        payout.setStatus(status);
        payout.setSource(source);
        payout.setAmount(new BigDecimal(amount));
        payout.setMethod(PayoutMethod.UPI);
        payout.setUpiId("creator@okhdfc");
        return payout;
    }

    @Test
    void failedPayoutWithoutRemarkIsRejected() {
        assertThrows(BadRequestException.class,
                () -> service.markFailed("payout-1", ADMIN_ID, "  "));
        assertThrows(BadRequestException.class,
                () -> service.markFailed("payout-1", ADMIN_ID, null));
        verify(payoutRepository, never()).findByIdForUpdate(anyString());
    }

    @Test
    void failedPayoutReturnsAmountToAvailableBalance() {
        Pageable pageable = PageRequest.of(0, 20);
        PartnerEarning earning = earning();
        PayoutRequest payout = payout(PayoutStatus.REQUESTED, "2000");
        when(earningRepository.findByPartnerUserId(PARTNER_ID)).thenReturn(List.of(earning));
        when(earningRepository.findByPartnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(earning), pageable, 1));
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of(payout));
        when(payoutRepository.findByIdForUpdate(payout.getId())).thenReturn(Optional.of(payout));
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin()));
        when(payoutRepository.save(any(PayoutRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Whole unlocked 2000 is held by the REQUESTED payout.
        assertMoney("0", service.getEarnings(PARTNER_ID, pageable).availableBalance());

        AdminPayoutResponse failed = service.markFailed(payout.getId(), ADMIN_ID, "Bank account closed");

        assertEquals(PayoutStatus.FAILED, failed.status());
        assertEquals("Bank account closed", failed.remark());
        assertEquals(ADMIN_ID, failed.processedByUserId());
        assertEquals(NOW, failed.processedAt());
        // Amount is back in the available balance.
        assertMoney("2000", service.getEarnings(PARTNER_ID, pageable).availableBalance());
    }

    @Test
    void markPaidStoresProcessorAndShowsFullAccountToAdmin() {
        PayoutRequest payout = payout(PayoutStatus.REQUESTED, "2000");
        when(payoutRepository.findByIdForUpdate(payout.getId())).thenReturn(Optional.of(payout));
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin()));
        when(payoutRepository.save(any(PayoutRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminPayoutResponse paid = service.markPaid(payout.getId(), ADMIN_ID, "UTR123");

        assertEquals(PayoutStatus.PAID, paid.status());
        assertEquals("123456789012", paid.accountNumber());
        assertEquals(ADMIN_ID, paid.processedByUserId());
        assertEquals(NOW, paid.processedAt());
    }

    @Test
    void alreadyProcessedPayoutCannotBeProcessedAgain() {
        PayoutRequest payout = payout(PayoutStatus.PAID, "2000");
        when(payoutRepository.findByIdForUpdate(payout.getId())).thenReturn(Optional.of(payout));

        assertThrows(BadRequestException.class,
                () -> service.markFailed(payout.getId(), ADMIN_ID, "too late"));
        verify(payoutRepository, never()).save(any());
    }

    @Test
    void saveBankPayoutDetailsNormalizesAndMasks() {
        when(userRepository.findById(PARTNER_ID)).thenReturn(Optional.of(partner()));
        when(payoutDetailsRepository.findByUserId(PARTNER_ID)).thenReturn(Optional.empty());
        when(payoutDetailsRepository.save(any(PayoutDetails.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PayoutDetailsResponse response = service.savePayoutDetails(PARTNER_ID,
                new PayoutDetailsRequest(PayoutMethod.BANK, "Partner One",
                        "1234 5678 9012", "hdfc0001234", null));

        assertTrue(response.configured());
        assertEquals("****9012", response.maskedAccountNumber());
        assertEquals("HDFC0001234", response.ifsc());
    }

    @Test
    void saveBankPayoutDetailsRejectsInvalidIfsc() {
        when(userRepository.findById(PARTNER_ID)).thenReturn(Optional.of(partner()));
        when(payoutDetailsRepository.findByUserId(PARTNER_ID)).thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> service.savePayoutDetails(PARTNER_ID,
                new PayoutDetailsRequest(PayoutMethod.BANK, "Partner One",
                        "123456789012", "BADIFSC", null)));
        verify(payoutDetailsRepository, never()).save(any());
    }

    @Test
    void availableReferralEarningJoinsPayoutBalancePendingCountsLocked() {
        Pageable pageable = PageRequest.of(0, 20);
        // Referral earning Rs 200 on a completed booking: available now.
        com.bookfarmvilla.entity.ReferralEarning availableEarning =
                new com.bookfarmvilla.entity.ReferralEarning();
        Booking completed = booking(new BigDecimal("10000"));
        completed.setStatus(BookingStatus.COMPLETED);
        availableEarning.setBooking(completed);
        availableEarning.setAmount(new BigDecimal("200.00"));
        availableEarning.setAvailableAt(Instant.parse("2027-01-01T00:00:00Z"));
        // Listing earning Rs 100, checkout still ahead: pending/locked.
        com.bookfarmvilla.entity.ReferralEarning pendingEarning =
                new com.bookfarmvilla.entity.ReferralEarning();
        pendingEarning.setBooking(booking(new BigDecimal("10000")));
        pendingEarning.setAmount(new BigDecimal("100.00"));
        pendingEarning.setAvailableAt(Instant.parse("2027-01-01T00:00:00Z"));
        when(earningRepository.findByPartnerUserId(PARTNER_ID)).thenReturn(List.of());
        when(earningRepository.findByPartnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));
        when(referralEarningRepository.findByEarnerUserId(PARTNER_ID))
                .thenReturn(List.of(availableEarning, pendingEarning));
        when(payoutRepository.findByUserId(PARTNER_ID)).thenReturn(List.of());

        PartnerEarningsResponse response = service.getEarnings(PARTNER_ID, pageable);

        assertMoney("200", response.availableBalance());
        assertMoney("100", response.lockedBalance());
        assertMoney("300", response.totalEarningAmount());
    }

    private void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + actual);
    }

    private User partner() {
        User user = new User();
        user.setId(PARTNER_ID);
        user.setName("Partner One");
        user.setPhone("9876543210");
        return user;
    }

    private User admin() {
        User user = new User();
        user.setId(ADMIN_ID);
        user.setName("Admin One");
        return user;
    }

    private Booking booking(BigDecimal amount) {
        Property property = new Property();
        property.setId("property-1");
        property.setTitle("Farm House");
        property.setType(PropertyType.FARMHOUSE);
        property.setOwnerUser(partner());

        Booking booking = new Booking();
        booking.setId("booking-1");
        booking.setBookingNumber("BFV-1");
        booking.setCustomerName("Customer One");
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

    /** Earning for venue 10000: withdrawal open, locked not yet open at NOW. */
    private PartnerEarning earning() {
        PartnerEarning earning = new PartnerEarning();
        earning.setId("earning-1");
        earning.setBooking(booking(new BigDecimal("10000")));
        earning.setPartnerUser(partner());
        earning.setVenueAmount(new BigDecimal("10000.00"));
        earning.setWithdrawalShareAmount(new BigDecimal("2000.00"));
        earning.setCommissionAmount(new BigDecimal("1000.00"));
        earning.setLockedAmount(new BigDecimal("1000.00"));
        earning.setWithdrawalOpensAt(Instant.parse("2026-12-23T08:30:00Z"));
        earning.setLockedOpensAt(Instant.parse("2026-12-31T17:30:00Z"));
        return earning;
    }

    private PayoutRequest payout(PayoutStatus status, String amount) {
        PayoutRequest payout = new PayoutRequest();
        payout.setId("payout-" + status + "-" + amount);
        payout.setUser(partner());
        payout.setAmount(new BigDecimal(amount));
        payout.setMethod(PayoutMethod.BANK);
        payout.setAccountHolderName("Partner One");
        payout.setAccountNumber("123456789012");
        payout.setIfsc("HDFC0001234");
        payout.setStatus(status);
        return payout;
    }

    private PayoutDetails bankDetails() {
        PayoutDetails details = new PayoutDetails();
        details.setId("details-1");
        details.setUser(partner());
        details.setMethod(PayoutMethod.BANK);
        details.setAccountHolderName("Partner One");
        details.setAccountNumber("123456789012");
        details.setIfsc("HDFC0001234");
        return details;
    }
}
