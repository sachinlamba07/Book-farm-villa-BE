package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.InAppNotificationResponse;
import com.bookfarmvilla.dto.response.NotificationsListResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.CreatorCoupon;
import com.bookfarmvilla.entity.InAppNotification;
import com.bookfarmvilla.entity.PartnerEarning;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.InAppNotificationRepository;
import com.bookfarmvilla.repository.PartnerEarningRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import com.bookfarmvilla.util.EarningUnlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Per-user in-app notifications (bell icon in the app).
 * Strictly scoped to the authenticated user. Creating a notification is
 * best-effort and MUST never fail or roll back the parent booking, payout,
 * approval, or ticket transaction.
 */
@Service
public class InAppNotificationService {

    private static final Logger log = LoggerFactory.getLogger(InAppNotificationService.class);

    private final InAppNotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final PartnerEarningRepository partnerEarningRepository;
    private final ReferralEarningRepository referralEarningRepository;
    private final Clock clock;
    private Executor notificationExecutor;

    public InAppNotificationService(InAppNotificationRepository notificationRepository,
                                    UserRepository userRepository,
                                    PartnerEarningRepository partnerEarningRepository,
                                    ReferralEarningRepository referralEarningRepository,
                                    Clock clock) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.partnerEarningRepository = partnerEarningRepository;
        this.referralEarningRepository = referralEarningRepository;
        this.clock = clock;
    }

    @Autowired(required = false)
    void setNotificationExecutor(@Qualifier("notificationExecutor") Executor notificationExecutor) {
        this.notificationExecutor = notificationExecutor;
    }

    /**
     * Best-effort notification insert. When called inside an active DB
     * transaction, schedules the insert after commit (on notificationExecutor
     * when available) so it never deadlocks the small Hikari pool and can
     * NEVER fail or roll back the parent business operation.
     */
    public void notifySafely(String userId, String type, String title, String body,
                             String targetType, String targetId) {
        if (userId == null || userId.isBlank() || title == null || body == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()
                && notificationExecutor != null) {
            try {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            notificationExecutor.execute(() ->
                                    persistSafely(userId, type, title, body, targetType, targetId));
                        } catch (Exception ex) {
                            log.error("Failed to dispatch in-app notification type={} ({})",
                                    type, ex.getClass().getSimpleName());
                        }
                    }
                });
                return;
            } catch (Exception ex) {
                log.error("Failed to register notification afterCommit hook ({})",
                        ex.getClass().getSimpleName());
                return;
            }
        }
        persistSafely(userId, type, title, body, targetType, targetId);
    }

    private void persistSafely(String userId, String type, String title, String body,
                               String targetType, String targetId) {
        try {
            String normalizedType = type == null || type.isBlank() ? "GENERAL" : type.trim();
            if ("EARNING_UNLOCKED".equals(normalizedType)
                    && targetType != null && targetId != null
                    && notificationRepository.existsByUser_IdAndTypeAndTargetTypeAndTargetId(
                            userId, normalizedType, targetType, targetId)) {
                return;
            }
            User user = userRepository.findById(userId).orElse(null);
            if (user == null) {
                return;
            }
            InAppNotification notification = new InAppNotification();
            notification.setUser(user);
            notification.setType(normalizedType);
            notification.setTitle(title.trim());
            notification.setBody(body.trim());
            notification.setTargetType(targetType);
            notification.setTargetId(targetId);
            notification.setRead(false);
            notificationRepository.save(notification);
        } catch (Exception ex) {
            log.error("Failed to create in-app notification type={} targetType={} ({})",
                    type, targetType, ex.getClass().getSimpleName());
        }
    }

    @Transactional(readOnly = true)
    public NotificationsListResponse listForUser(String userId) {
        List<InAppNotificationResponse> items = notificationRepository
                .findByUser_IdOrderByCreatedAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
        long unreadCount = notificationRepository.countByUser_IdAndReadFalse(userId);
        return new NotificationsListResponse(items, unreadCount);
    }

    /** Marks a single notification read only if it belongs to this user. */
    @Transactional
    public Map<String, Object> markRead(String userId, String notificationId) {
        InAppNotification notification = notificationRepository
                .findByIdAndUser_Id(notificationId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Notification", notificationId));
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now(clock));
            notificationRepository.save(notification);
        }
        long unreadCount = notificationRepository.countByUser_IdAndReadFalse(userId);
        return Map.of("read", true, "unreadCount", unreadCount);
    }

    @Transactional
    public Map<String, Object> markAllRead(String userId) {
        int marked = notificationRepository.markAllReadForUser(userId, Instant.now(clock));
        return Map.of("markedRead", marked, "unreadCount", 0L);
    }

    /**
     * Emits unlock notifications once for any PartnerEarning / ReferralEarning
     * whose locked balance has become available. Safe to call both on checkout
     * tap and from the hourly scheduler.
     */
    @Transactional
    public int notifyNewlyUnlockedEarnings() {
        Instant now = Instant.now(clock);
        int sent = 0;
        try {
            for (PartnerEarning earning : partnerEarningRepository.findUnnotified()) {
                if (handlePartnerUnlock(earning, now)) {
                    sent++;
                }
            }
        } catch (Exception ex) {
            log.error("Error checking unlocked partner earnings ({})", ex.getClass().getSimpleName());
        }
        try {
            for (ReferralEarning earning : referralEarningRepository.findUnnotified()) {
                if (handleReferralUnlock(earning, now)) {
                    sent++;
                }
            }
        } catch (Exception ex) {
            log.error("Error checking unlocked referral earnings ({})", ex.getClass().getSimpleName());
        }
        return sent;
    }

    /** Emit unlock notification specifically for one booking (called right after checkout tap). */
    @Transactional
    public void notifyUnlockedForBooking(String bookingId) {
        if (bookingId == null || bookingId.isBlank()) {
            return;
        }
        Instant now = Instant.now(clock);
        try {
            partnerEarningRepository.findByBookingId(bookingId)
                    .ifPresent(earning -> handlePartnerUnlock(earning, now));
            for (ReferralEarning earning : referralEarningRepository.findByBookingId(bookingId)) {
                handleReferralUnlock(earning, now);
            }
        } catch (Exception ex) {
            log.error("Failed unlock notification check for bookingId={} ({})",
                    bookingId, ex.getClass().getSimpleName());
        }
    }

    private boolean handlePartnerUnlock(PartnerEarning earning, Instant now) {
        if (earning == null || earning.isUnlockNotified()) {
            return false;
        }
        Booking booking = earning.getBooking();
        User partnerUser = earning.getPartnerUser();
        if (booking == null || partnerUser == null
                || isIneligibleBooking(booking)
                || earning.getLockedAmount() == null
                || earning.getLockedAmount().signum() <= 0) {
            return false;
        }
        // Only the actual property owner receives PartnerEarning unlock alerts.
        Property property = booking.getProperty();
        if (property != null && property.getOwnerUser() != null
                && !property.getOwnerUser().getId().equals(partnerUser.getId())) {
            log.warn("Skipped mismatched partner unlock notification earningId={} bookingId={}",
                    earning.getId(), booking.getId());
            return false;
        }
        if (!EarningUnlock.isOpen(earning.getLockedOpensAt(), booking, now)) {
            return false;
        }
        if (partnerEarningRepository.claimUnlockNotification(earning.getId()) == 0) {
            return false;
        }
        earning.setUnlockNotified(true);
        String amount = formatAmount(earning.getLockedAmount());
        String propLabel = property != null && property.getTitle() != null && !property.getTitle().isBlank()
                ? property.getTitle()
                : null;
        String body = propLabel != null
                ? "Rs. " + amount + " from " + propLabel + " has moved from Locked to Available balance."
                : "Rs. " + amount + " has moved from Locked to Available balance.";
        notifySafely(partnerUser.getId(),
                "EARNING_UNLOCKED", "Earning unlocked", body, "EARNING", earning.getId());
        return true;
    }

    private boolean handleReferralUnlock(ReferralEarning earning, Instant now) {
        if (earning == null || earning.isUnlockNotified()) {
            return false;
        }
        Booking booking = earning.getBooking();
        User earner = earning.getEarnerUser();
        if (booking == null || earner == null
                || earning.isCancelled()
                || isIneligibleBooking(booking)
                || earning.getAmount() == null
                || earning.getAmount().signum() <= 0) {
            return false;
        }
        if (!isAuthorizedReferralRecipient(earning, earner)) {
            log.warn("Skipped mismatched referral unlock notification earningId={} source={}",
                    earning.getId(), earning.getSourceType());
            return false;
        }
        if (!earning.isAvailableAt(now)) {
            return false;
        }
        if (referralEarningRepository.claimUnlockNotification(earning.getId()) == 0) {
            return false;
        }
        earning.setUnlockNotified(true);
        String amount = formatAmount(earning.getAmount());
        // Privacy rule: ONLY the verified LISTING referrer of a property may see its
        // originalPropertyName. REFERRAL and CREATOR_COUPON earners ALWAYS see the
        // public code title (never the original property name).
        String propName = propertyLabelFor(earning.getProperty(), earning.getSourceType());
        String body = "Rs. " + amount + " from " + propName
                + " has moved from Locked to Available balance.";
        notifySafely(earner.getId(),
                "EARNING_UNLOCKED", "Earning unlocked", body, "EARNING", earning.getId());
        return true;
    }

    private boolean isAuthorizedReferralRecipient(ReferralEarning earning, User earner) {
        ReferralEarningSource source = earning.getSourceType();
        if (source == ReferralEarningSource.LISTING) {
            Property property = earning.getProperty();
            if (property == null) {
                return false;
            }
            User listedBy = property.getListingReferrerUser();
            if (listedBy != null) {
                return listedBy.getId().equals(earner.getId());
            }
            // Phone-only fallback when listingReferrerUser link was not attached yet.
            String propPhone = MobileAuthService.normalizePhoneSafe(property.getListingReferrerPhone());
            String earnerPhone = MobileAuthService.normalizePhoneSafe(earner.getPhone());
            return propPhone != null && propPhone.equals(earnerPhone);
        }
        if (source == ReferralEarningSource.CREATOR_COUPON) {
            CreatorCoupon coupon = earning.getCoupon();
            if (coupon == null) {
                return false;
            }
            if (coupon.getCreatorUser() != null) {
                return coupon.getCreatorUser().getId().equals(earner.getId());
            }
            String couponPhone = MobileAuthService.normalizePhoneSafe(coupon.getCreatorPhone());
            String earnerPhone = MobileAuthService.normalizePhoneSafe(earner.getPhone());
            return couponPhone != null && couponPhone.equals(earnerPhone);
        }
        return true;
    }

    private static String propertyLabelFor(Property property, ReferralEarningSource source) {
        if (property == null) {
            return "a booking";
        }
        if (source == ReferralEarningSource.LISTING
                && property.getOriginalPropertyName() != null
                && !property.getOriginalPropertyName().isBlank()) {
            return property.getOriginalPropertyName();
        }
        return property.getTitle() != null && !property.getTitle().isBlank()
                ? property.getTitle()
                : "a booking";
    }

    private static boolean isIneligibleBooking(Booking booking) {
        return booking.getStatus() == BookingStatus.CANCELLED
                || booking.getPaymentStatus() == PaymentStatus.REFUNDED
                || booking.getPaymentStatus() == PaymentStatus.UNPAID;
    }

    static String formatAmount(BigDecimal amount) {
        if (amount == null) {
            return "0";
        }
        return amount.stripTrailingZeros().toPlainString();
    }

    private InAppNotificationResponse toResponse(InAppNotification n) {
        return new InAppNotificationResponse(
                n.getId(),
                n.getType(),
                n.getTitle(),
                n.getBody(),
                n.getTargetType(),
                n.getTargetId(),
                n.isRead(),
                n.getCreatedAt());
    }
}
