package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.CreatePayoutRequest;
import com.bookfarmvilla.dto.request.PayoutDetailsRequest;
import com.bookfarmvilla.dto.response.AdminPayoutResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.PartnerEarningResponse;
import com.bookfarmvilla.dto.response.PartnerEarningsResponse;
import com.bookfarmvilla.dto.response.PartnerPayoutResponse;
import com.bookfarmvilla.dto.response.PayoutDetailsResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.PartnerEarning;
import com.bookfarmvilla.entity.PayoutDetails;
import com.bookfarmvilla.entity.PayoutRequest;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PayoutMethod;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.entity.enums.PayoutStatus;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.PartnerEarningRepository;
import com.bookfarmvilla.repository.PayoutDetailsRepository;
import com.bookfarmvilla.repository.PayoutRequestRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import com.bookfarmvilla.util.EarningUnlock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * Partner money system (mobile Slice 3).
 *
 * Rules: the money base is the venue amount, excluding GST and
 * coupon/discount. Booking.amount is stored as venue - discount + GST (see
 * BookingService.validateAmountBreakdown), so venue = amount + discount -
 * GST. The advance split of the venue amount is 20% partner withdrawal
 * share + 10% company commission + 10% locked. The withdrawal share opens
 * 7 days before the booking (check-in) date at 2:00 PM IST. The locked part
 * opens immediately on the partner's Check-out tap, or 36 hours after the
 * booking date if Check-out is never tapped (Nitin rule, 29 Dec); see
 * EarningUnlock for the read-time rule that also frees rows stored under
 * the old modelled check-out + 12 hours time. Cancelled bookings'
 * earnings count towards no balance.
 *
 * Balances are always computed from earnings + payout requests, never
 * stored: available = unlocked earning parts - REQUESTED payouts - PAID
 * payouts. A FAILED payout therefore returns its amount automatically.
 *
 * Slice 4: available Refer &amp; Earn earnings (referral / creator coupon /
 * listing 1%) join this same balance, and pending ones count as locked,
 * so one payout-details + payout-request flow withdraws everything a
 * user has earned. Cancelled bookings' referral earnings count nowhere.
 */
@Service
public class PartnerMoneyService {

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal WITHDRAWAL_PERCENT = new BigDecimal("20");
    private static final BigDecimal COMMISSION_PERCENT = new BigDecimal("10");
    private static final BigDecimal LOCKED_PERCENT = new BigDecimal("10");
    private static final LocalTime WITHDRAWAL_OPEN_TIME = LocalTime.of(14, 0);

    private final PartnerEarningRepository earningRepository;
    private final PayoutRequestRepository payoutRepository;
    private final PayoutDetailsRepository payoutDetailsRepository;
    private final ReferralEarningRepository referralEarningRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final PushNotificationService pushNotificationService;
    private InAppNotificationService inAppNotificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }

    public PartnerMoneyService(PartnerEarningRepository earningRepository,
                               PayoutRequestRepository payoutRepository,
                               PayoutDetailsRepository payoutDetailsRepository,
                               ReferralEarningRepository referralEarningRepository,
                               UserRepository userRepository,
                               Clock clock,
                               PushNotificationService pushNotificationService) {
        this.earningRepository = earningRepository;
        this.payoutRepository = payoutRepository;
        this.payoutDetailsRepository = payoutDetailsRepository;
        this.referralEarningRepository = referralEarningRepository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.pushNotificationService = pushNotificationService;
    }

    /**
     * Creates the money split for a booking whose advance payment has been
     * confirmed. Idempotent per booking: a second call returns the existing
     * row and changes nothing. Returns empty (no row, no error) when there
     * is nobody to pay or nothing to split - booking has no property, the
     * property has no assigned owner yet, the booking is cancelled, or the
     * venue amount is not positive - so callers in the existing booking
     * flow can never break because of the money system.
     */
    @Transactional
    public Optional<PartnerEarning> createForBooking(Booking booking) {
        if (booking == null || booking.getId() == null) {
            return Optional.empty();
        }
        Optional<PartnerEarning> existing = earningRepository.findByBookingId(booking.getId());
        if (existing.isPresent()) {
            return existing;
        }
        if (booking.getStatus() == BookingStatus.CANCELLED
                // Split sirf paid / partially paid booking par; unpaid
                // ya refunded par koi earning record nahi banti.
                || (booking.getPaymentStatus() != PaymentStatus.PAID
                        && booking.getPaymentStatus() != PaymentStatus.PARTIALLY_PAID)
                || booking.getProperty() == null
                || booking.getProperty().getOwnerUser() == null) {
            return Optional.empty();
        }
        BigDecimal venueAmount = venueAmount(booking);
        if (venueAmount.signum() <= 0) {
            return Optional.empty();
        }

        PartnerEarning earning = new PartnerEarning();
        earning.setBooking(booking);
        earning.setPartnerUser(booking.getProperty().getOwnerUser());
        earning.setVenueAmount(venueAmount);
        earning.setWithdrawalShareAmount(percentOf(venueAmount, WITHDRAWAL_PERCENT));
        earning.setCommissionAmount(percentOf(venueAmount, COMMISSION_PERCENT));
        earning.setLockedAmount(percentOf(venueAmount, LOCKED_PERCENT));
        earning.setWithdrawalOpensAt(withdrawalOpensAt(booking));
        earning.setLockedOpensAt(lockedOpensAt(booking));
        return Optional.of(earningRepository.save(earning));
    }

    @Transactional(readOnly = true)
    public PartnerEarningsResponse getEarnings(String userId, Pageable pageable) {
        Instant now = Instant.now(clock);
        Balance balance = balance(userId, now);
        Page<PartnerEarning> page = earningRepository.findByPartnerUserId(userId, unsorted(pageable));
        return new PartnerEarningsResponse(
                balance.available(),
                balance.locked(),
                balance.paid(),
                balance.pending(),
                balance.totalEarning(),
                balance.totalCommission(),
                PageResponse.from(page.map(earning -> toEarningResponse(earning, now))));
    }

    @Transactional(readOnly = true)
    public PageResponse<PartnerPayoutResponse> listOwnPayouts(String userId, Pageable pageable) {
        return listOwnPayouts(userId, null, pageable);
    }

    @Transactional(readOnly = true)
    public PageResponse<PartnerPayoutResponse> listOwnPayouts(
            String userId, PayoutSource source, Pageable pageable) {
        Page<PayoutRequest> page;
        if (source == null) {
            page = payoutRepository.findByUserId(userId, unsorted(pageable));
        } else if (source == PayoutSource.LISTING) {
            // Legacy pre-V38 payouts (source IS NULL) belong to LISTING history in the app.
            page = payoutRepository.findByUserIdForListing(userId, unsorted(pageable));
        } else {
            page = payoutRepository.findByUserIdAndSource(userId, source, unsorted(pageable));
        }
        return PageResponse.from(page.map(this::toPartnerPayoutResponse));
    }

    /**
     * Requests a payout strictly from the requested wallet source's available
     * balance (LISTING = Listing Partner 1%, PROMO = Promo Partner / Content
     * Creator 2%). Missing or invalid source is rejected; balances never mix.
     * The user row is locked first so simultaneous requests serialize and
     * cannot overdraw.
     */
    @Transactional
    public PartnerPayoutResponse requestPayout(String userId, CreatePayoutRequest request) {
        PayoutSource source = parseRequiredSource(request.source());
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw new BadRequestException("Amount must be more than zero");
        }
        PayoutDetails details = payoutDetailsRepository.findByUserId(userId)
                .orElseThrow(() -> new BadRequestException(
                        "Add your payout details (bank account or UPI) before requesting a payout"));
        BigDecimal available = availableForSource(userId, source, Instant.now(clock));
        if (amount.compareTo(available) > 0) {
            String label = source == PayoutSource.LISTING ? "Listing Partner 1%" : "Promo Partner 2%";
            throw new BadRequestException(
                    "Amount is more than your available " + label + " balance of " + available.toPlainString());
        }

        PayoutRequest payout = new PayoutRequest();
        payout.setUser(user);
        payout.setAmount(amount);
        payout.setMethod(details.getMethod());
        payout.setAccountHolderName(details.getAccountHolderName());
        payout.setAccountNumber(details.getAccountNumber());
        payout.setIfsc(details.getIfsc());
        payout.setUpiId(details.getUpiId());
        payout.setStatus(PayoutStatus.REQUESTED);
        payout.setSource(source);
        return toPartnerPayoutResponse(payoutRepository.save(payout));
    }

    /**
     * Strictly parses a required payout source (LISTING or PROMO).
     * Never guesses a default so money cannot be deducted from the wrong bucket.
     */
    public static PayoutSource parseRequiredSource(String rawSource) {
        if (rawSource == null || rawSource.isBlank()) {
            throw new BadRequestException("Payout source is required and must be LISTING or PROMO.");
        }
        return parseOptionalSource(rawSource);
    }

    /** Strictly parses an optional payout source filter; null/blank returns null. */
    public static PayoutSource parseOptionalSource(String rawSource) {
        if (rawSource == null || rawSource.isBlank()) {
            return null;
        }
        String normalized = rawSource.trim().toUpperCase();
        if ("LISTING".equals(normalized)) {
            return PayoutSource.LISTING;
        }
        if ("PROMO".equals(normalized)) {
            return PayoutSource.PROMO;
        }
        throw new BadRequestException("Invalid payout source '" + rawSource.trim()
                + "'. Allowed values are LISTING or PROMO.");
    }

    /**
     * Available balance computed strictly for one wallet source:
     * - LISTING: Listing Partner 1% (ReferralEarning.LISTING) + Partner Mode
     *   owner earnings (PartnerEarning), minus LISTING payouts.
     * - PROMO:   Promo Partner / Content Creator 2% (ReferralEarning.CREATOR_COUPON)
     *   ONLY, minus PROMO payouts.
     * LISTING and PROMO NEVER mix.
     */
    public BigDecimal availableForSource(String userId, PayoutSource source, Instant now) {
        BigDecimal unlocked = BigDecimal.ZERO;
        if (source == PayoutSource.LISTING) {
            for (PartnerEarning earning : earningRepository.findByPartnerUserId(userId)) {
                if (earning.getBooking() != null
                        && (earning.getBooking().getStatus() == BookingStatus.CANCELLED
                                || earning.getBooking().getPaymentStatus() == PaymentStatus.REFUNDED
                                || earning.getBooking().getPaymentStatus() == PaymentStatus.UNPAID)) {
                    continue;
                }
                if (!now.isBefore(earning.getWithdrawalOpensAt())) {
                    unlocked = unlocked.add(earning.getWithdrawalShareAmount());
                }
                if (EarningUnlock.isOpen(earning.getLockedOpensAt(), earning.getBooking(), now)) {
                    unlocked = unlocked.add(earning.getLockedAmount());
                }
            }
        }
        ReferralEarningSource earningSource = source == PayoutSource.LISTING
                ? ReferralEarningSource.LISTING
                : ReferralEarningSource.CREATOR_COUPON;
        for (ReferralEarning earning : referralEarningRepository.findByEarnerUserId(userId)) {
            if (earning.getSourceType() != earningSource || earning.isCancelled()) {
                continue;
            }
            if (earning.isAvailableAt(now)) {
                unlocked = unlocked.add(earning.getAmount());
            }
        }
        BigDecimal deducted = BigDecimal.ZERO;
        for (PayoutRequest payout : payoutRepository.findByUserId(userId)) {
            boolean matchesSource = source == PayoutSource.LISTING
                    ? (payout.getSource() == PayoutSource.LISTING || payout.getSource() == null)
                    : payout.getSource() == PayoutSource.PROMO;
            if (!matchesSource) {
                continue;
            }
            if (payout.getStatus() == PayoutStatus.PAID
                    || payout.getStatus() == PayoutStatus.REQUESTED) {
                deducted = deducted.add(payout.getAmount());
            }
        }
        return unlocked.subtract(deducted).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public PayoutDetailsResponse getPayoutDetails(String userId) {
        return payoutDetailsRepository.findByUserId(userId)
                .map(this::toPayoutDetailsResponse)
                .orElseGet(() -> new PayoutDetailsResponse(false, null, null, null, null, null, null));
    }

    @Transactional
    public PayoutDetailsResponse savePayoutDetails(String userId, PayoutDetailsRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        PayoutDetails details = payoutDetailsRepository.findByUserId(userId)
                .orElseGet(PayoutDetails::new);
        details.setUser(user);
        applyPayoutDetails(details, request);
        return toPayoutDetailsResponse(payoutDetailsRepository.save(details));
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminPayoutResponse> listPayoutsForAdmin(PayoutStatus status, Pageable pageable) {
        return listPayoutsForAdmin(status, null, pageable);
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminPayoutResponse> listPayoutsForAdmin(
            PayoutStatus status, PayoutSource source, Pageable pageable) {
        Pageable p = unsorted(pageable);
        Page<PayoutRequest> page;
        if (status != null && source != null) {
            page = payoutRepository.findByStatusAndSourceForAdmin(status, source, p);
        } else if (status != null) {
            page = payoutRepository.findByStatusForAdmin(status, p);
        } else if (source != null) {
            page = payoutRepository.findBySourceForAdmin(source, p);
        } else {
            page = payoutRepository.findAllForAdmin(p);
        }
        return PageResponse.from(page.map(this::toAdminPayoutResponse));
    }

    @Transactional
    public AdminPayoutResponse markPaid(String payoutId, String adminUserId, String remark) {
        PayoutRequest payout = getRequestedPayoutForUpdate(payoutId);
        payout.setStatus(PayoutStatus.PAID);
        payout.setRemark(blankToNull(remark));
        payout.setProcessedByUser(adminUser(adminUserId));
        payout.setProcessedAt(Instant.now(clock));
        PayoutRequest saved = payoutRepository.save(payout);
        pushNotificationService.notifyUser(saved.getUser().getId(),
                "Payout sent",
                "Your payout of Rs. " + saved.getAmount().stripTrailingZeros().toPlainString()
                        + " has been sent.",
                java.util.Map.of("type", "PAYOUT_PAID", "payoutId", saved.getId()));
        if (inAppNotificationService != null) {
            String amt = saved.getAmount().stripTrailingZeros().toPlainString();
            String body = saved.getRemark() != null && !saved.getRemark().isBlank()
                    ? "Your payout of Rs. " + amt + " has been paid. Note: " + saved.getRemark()
                    : "Your payout of Rs. " + amt + " has been paid.";
            inAppNotificationService.notifySafely(
                    saved.getUser().getId(), "PAYOUT_PAID", "Payout paid", body, "PAYOUT", saved.getId());
        }
        return toAdminPayoutResponse(saved);
    }

    /**
     * Marks a payout FAILED. Remark is compulsory (the partner sees why).
     * The amount returns to the partner's available balance automatically,
     * because only REQUESTED and PAID payouts deduct from it.
     */
    @Transactional
    public AdminPayoutResponse markFailed(String payoutId, String adminUserId, String remark) {
        if (remark == null || remark.isBlank()) {
            throw new BadRequestException("Remark is required when a payout fails");
        }
        PayoutRequest payout = getRequestedPayoutForUpdate(payoutId);
        payout.setStatus(PayoutStatus.FAILED);
        payout.setRemark(remark.trim());
        payout.setProcessedByUser(adminUser(adminUserId));
        payout.setProcessedAt(Instant.now(clock));
        PayoutRequest saved = payoutRepository.save(payout);
        pushNotificationService.notifyUser(saved.getUser().getId(),
                "Payout could not be sent",
                "Your payout could not be sent: " + saved.getRemark()
                        + " The amount is back in your available balance.",
                java.util.Map.of("type", "PAYOUT_FAILED", "payoutId", saved.getId()));
        if (inAppNotificationService != null) {
            inAppNotificationService.notifySafely(
                    saved.getUser().getId(),
                    "PAYOUT_FAILED",
                    "Payout failed",
                    "Your payout failed: " + saved.getRemark()
                            + " The amount is back in your available balance.",
                    "PAYOUT",
                    saved.getId());
        }
        return toAdminPayoutResponse(saved);
    }

    private PayoutRequest getRequestedPayoutForUpdate(String payoutId) {
        PayoutRequest payout = payoutRepository.findByIdForUpdate(payoutId)
                .orElseThrow(() -> ResourceNotFoundException.of("PayoutRequest", payoutId));
        if (payout.getStatus() != PayoutStatus.REQUESTED) {
            throw new BadRequestException(
                    "Only a REQUESTED payout can be processed; this payout is already " + payout.getStatus());
        }
        return payout;
    }

    private User adminUser(String adminUserId) {
        return userRepository.findById(adminUserId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
    }

    private void applyPayoutDetails(PayoutDetails details, PayoutDetailsRequest request) {
        if (request.method() == null) {
            throw new BadRequestException("Payout method is required");
        }
        details.setMethod(request.method());
        if (request.method() == PayoutMethod.BANK) {
            String holderName = requireText(request.accountHolderName(), "Account holder name is required");
            String accountNumber = requireText(request.accountNumber(), "Account number is required")
                    .replace(" ", "");
            if (!accountNumber.matches("[0-9]{6,34}")) {
                throw new BadRequestException("Account number must be 6 to 34 digits");
            }
            String ifsc = requireText(request.ifsc(), "IFSC is required").toUpperCase();
            if (!ifsc.matches("[A-Z]{4}0[A-Z0-9]{6}")) {
                throw new BadRequestException("IFSC is not valid");
            }
            details.setAccountHolderName(holderName);
            details.setAccountNumber(accountNumber);
            details.setIfsc(ifsc);
            details.setUpiId(null);
        } else {
            String upiId = requireText(request.upiId(), "UPI id is required");
            if (!upiId.matches("[A-Za-z0-9._-]{2,}@[A-Za-z]{2,}")) {
                throw new BadRequestException("UPI id is not valid");
            }
            details.setAccountHolderName(blankToNull(request.accountHolderName()));
            details.setAccountNumber(null);
            details.setIfsc(null);
            details.setUpiId(upiId);
        }
    }

    private Balance balance(String userId, Instant now) {
        BigDecimal unlocked = BigDecimal.ZERO;
        BigDecimal locked = BigDecimal.ZERO;
        BigDecimal totalEarning = BigDecimal.ZERO;
        BigDecimal totalCommission = BigDecimal.ZERO;
        List<PartnerEarning> earnings = earningRepository.findByPartnerUserId(userId);
        for (PartnerEarning earning : earnings) {
            if (earning.getBooking() != null
                    && (earning.getBooking().getStatus() == BookingStatus.CANCELLED
                            || earning.getBooking().getPaymentStatus() == PaymentStatus.REFUNDED
                            || earning.getBooking().getPaymentStatus() == PaymentStatus.UNPAID)) {
                continue;
            }
            totalEarning = totalEarning
                    .add(earning.getWithdrawalShareAmount())
                    .add(earning.getLockedAmount());
            totalCommission = totalCommission.add(earning.getCommissionAmount());
            if (!now.isBefore(earning.getWithdrawalOpensAt())) {
                unlocked = unlocked.add(earning.getWithdrawalShareAmount());
            } else {
                locked = locked.add(earning.getWithdrawalShareAmount());
            }
            if (EarningUnlock.isOpen(earning.getLockedOpensAt(), earning.getBooking(), now)) {
                unlocked = unlocked.add(earning.getLockedAmount());
            } else {
                locked = locked.add(earning.getLockedAmount());
            }
        }
        for (ReferralEarning earning : referralEarningRepository.findByEarnerUserId(userId)) {
            if (earning.isCancelled()) {
                continue;
            }
            totalEarning = totalEarning.add(earning.getAmount());
            if (earning.isAvailableAt(now)) {
                unlocked = unlocked.add(earning.getAmount());
            } else {
                locked = locked.add(earning.getAmount());
            }
        }
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal pending = BigDecimal.ZERO;
        for (PayoutRequest payout : payoutRepository.findByUserId(userId)) {
            if (payout.getStatus() == PayoutStatus.PAID) {
                paid = paid.add(payout.getAmount());
            } else if (payout.getStatus() == PayoutStatus.REQUESTED) {
                pending = pending.add(payout.getAmount());
            }
            // FAILED deducts nothing: its amount is back in available.
        }
        return new Balance(unlocked.subtract(paid).subtract(pending),
                locked, paid, pending, totalEarning, totalCommission);
    }

    /** Venue amount excluding GST and coupon/discount: amount + discount - GST. */
    private BigDecimal venueAmount(Booking booking) {
        BigDecimal amount = nullToZero(booking.getAmount());
        BigDecimal discount = nullToZero(booking.getDiscountAmount());
        BigDecimal gst = nullToZero(booking.getGstAmount());
        return amount.add(discount).subtract(gst).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal percentOf(BigDecimal base, BigDecimal percent) {
        return base.multiply(percent)
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }

    /** 7 days before the booking (check-in) date, 2:00 PM IST. */
    private Instant withdrawalOpensAt(Booking booking) {
        LocalDate bookingDate = booking.getCheckInDate() != null
                ? booking.getCheckInDate()
                : booking.getBookingDate();
        return bookingDate.minusDays(7).atTime(WITHDRAWAL_OPEN_TIME).atZone(IST).toInstant();
    }

    /**
     * Modelled locked-part unlock for a new row: later of scheduled
     * booking date + 36 hours and scheduled check-out (EarningUnlock). A
     * Check-out tap moves it to that moment, a Check-in tap to
     * booking date + 36 hours, whichever comes first.
     */
    private Instant lockedOpensAt(Booking booking) {
        return EarningUnlock.modelled(booking);
    }

    private PartnerEarningResponse toEarningResponse(PartnerEarning earning, Instant now) {
        Booking booking = earning.getBooking();
        boolean cancelled = booking != null
                && (booking.getStatus() == BookingStatus.CANCELLED
                        || booking.getPaymentStatus() == PaymentStatus.REFUNDED
                        || booking.getPaymentStatus() == PaymentStatus.UNPAID);
        return new PartnerEarningResponse(
                earning.getId(),
                booking != null ? booking.getId() : null,
                booking != null ? booking.getBookingNumber() : null,
                booking != null && booking.getProperty() != null ? booking.getProperty().getId() : null,
                booking != null && booking.getProperty() != null ? booking.getProperty().getTitle() : null,
                booking != null ? booking.getStatus() : null,
                earning.getVenueAmount(),
                earning.getWithdrawalShareAmount(),
                earning.getCommissionAmount(),
                earning.getLockedAmount(),
                earning.getWithdrawalOpensAt(),
                EarningUnlock.effective(earning.getLockedOpensAt(), booking, now),
                !cancelled && !now.isBefore(earning.getWithdrawalOpensAt()),
                EarningUnlock.isOpen(earning.getLockedOpensAt(), booking, now),
                earning.getCreatedAt());
    }

    private PartnerPayoutResponse toPartnerPayoutResponse(PayoutRequest payout) {
        // Legacy pre-V38 rows (source = null) represent LISTING payouts in the app;
        // Admin DTO keeps the raw nullable source so Admin displays "Source not recorded".
        PayoutSource effectiveSource = payout.getSource() != null ? payout.getSource() : PayoutSource.LISTING;
        return new PartnerPayoutResponse(
                payout.getId(),
                payout.getAmount(),
                payout.getMethod(),
                payout.getAccountHolderName(),
                maskAccountNumber(payout.getAccountNumber()),
                payout.getIfsc(),
                maskUpiId(payout.getUpiId()),
                payout.getStatus(),
                effectiveSource,
                payout.getRemark(),
                payout.getProcessedAt(),
                payout.getCreatedAt(),
                payout.getModifiedAt());
    }

    private AdminPayoutResponse toAdminPayoutResponse(PayoutRequest payout) {
        User user = payout.getUser();
        return new AdminPayoutResponse(
                payout.getId(),
                user != null ? user.getId() : null,
                user != null ? user.getName() : null,
                user != null ? user.getPhone() : null,
                payout.getAmount(),
                payout.getMethod(),
                payout.getAccountHolderName(),
                payout.getAccountNumber(),
                payout.getIfsc(),
                payout.getUpiId(),
                payout.getStatus(),
                payout.getSource(),
                payout.getRemark(),
                payout.getProcessedByUser() != null ? payout.getProcessedByUser().getId() : null,
                payout.getProcessedAt(),
                payout.getCreatedAt(),
                payout.getModifiedAt());
    }

    private PayoutDetailsResponse toPayoutDetailsResponse(PayoutDetails details) {
        return new PayoutDetailsResponse(
                true,
                details.getMethod(),
                details.getAccountHolderName(),
                maskAccountNumber(details.getAccountNumber()),
                details.getIfsc(),
                maskUpiId(details.getUpiId()),
                details.getModifiedAt());
    }

    /** "123456789012" -> "****9012". Short values are fully masked. */
    static String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return null;
        }
        String trimmed = accountNumber.trim();
        if (trimmed.length() <= 4) {
            return "****";
        }
        return "****" + trimmed.substring(trimmed.length() - 4);
    }

    /** "partner.name@okhdfc" -> "pa***@okhdfc". */
    static String maskUpiId(String upiId) {
        if (upiId == null || upiId.isBlank()) {
            return null;
        }
        String trimmed = upiId.trim();
        int at = trimmed.indexOf('@');
        if (at <= 2) {
            return "***" + (at >= 0 ? trimmed.substring(at) : "");
        }
        return trimmed.substring(0, 2) + "***" + trimmed.substring(at);
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(message);
        }
        return value.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private BigDecimal nullToZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    /** Ordering is fixed in the repository query; client sort is ignored. */
    private Pageable unsorted(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }

    private record Balance(
            BigDecimal available,
            BigDecimal locked,
            BigDecimal paid,
            BigDecimal pending,
            BigDecimal totalEarning,
            BigDecimal totalCommission) {
    }
}
