package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.InAppNotificationResponse;
import com.bookfarmvilla.dto.response.NotificationsListResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.InAppNotification;
import com.bookfarmvilla.entity.PartnerEarning;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.User;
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
            User user = userRepository.findById(userId).orElse(null);
            if (user == null) {
                return;
            }
            InAppNotification notification = new InAppNotification();
            notification.setUser(user);
            notification.setType(type == null || type.isBlank() ? "GENERAL" : type.trim());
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
                Booking booking = earning.getBooking();
                if (booking == null || earning.getPartnerUser() == null) {
                    continue;
                }
                if (EarningUnlock.isOpen(earning.getLockedOpensAt(), booking, now)) {
                    earning.setUnlockNotified(true);
                    partnerEarningRepository.save(earning);
                    String amount = formatAmount(earning.getLockedAmount());
                    String title = "Earning unlocked";
                    String body = "Rs. " + amount + " has moved from Locked to Available balance.";
                    notifySafely(earning.getPartnerUser().getId(),
                            "EARNING_UNLOCKED", title, body, "EARNING", earning.getId());
                    sent++;
                }
            }
        } catch (Exception ex) {
            log.error("Error checking unlocked partner earnings ({})", ex.getClass().getSimpleName());
        }
        try {
            for (ReferralEarning earning : referralEarningRepository.findUnnotified()) {
                if (earning.isCancelled() || earning.getEarnerUser() == null) {
                    continue;
                }
                if (earning.isAvailableAt(now)) {
                    earning.setUnlockNotified(true);
                    referralEarningRepository.save(earning);
                    String amount = formatAmount(earning.getAmount());
                    String propName = earning.getProperty() != null
                            ? (earning.getProperty().getOriginalPropertyName() != null
                                && !earning.getProperty().getOriginalPropertyName().isBlank()
                                    ? earning.getProperty().getOriginalPropertyName()
                                    : earning.getProperty().getTitle())
                            : "a booking";
                    String title = "Earning unlocked";
                    String body = "Rs. " + amount + " from " + propName
                            + " has moved from Locked to Available balance.";
                    notifySafely(earning.getEarnerUser().getId(),
                            "EARNING_UNLOCKED", title, body, "EARNING", earning.getId());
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
            partnerEarningRepository.findByBookingId(bookingId).ifPresent(earning -> {
                if (!earning.isUnlockNotified()
                        && earning.getPartnerUser() != null
                        && EarningUnlock.isOpen(earning.getLockedOpensAt(), earning.getBooking(), now)) {
                    earning.setUnlockNotified(true);
                    partnerEarningRepository.save(earning);
                    String amount = formatAmount(earning.getLockedAmount());
                    notifySafely(earning.getPartnerUser().getId(),
                            "EARNING_UNLOCKED",
                            "Earning unlocked",
                            "Rs. " + amount + " has moved from Locked to Available balance.",
                            "EARNING",
                            earning.getId());
                }
            });
            for (ReferralEarning earning : referralEarningRepository.findByBookingId(bookingId)) {
                if (!earning.isUnlockNotified()
                        && !earning.isCancelled()
                        && earning.getEarnerUser() != null
                        && earning.isAvailableAt(now)) {
                    earning.setUnlockNotified(true);
                    referralEarningRepository.save(earning);
                    String amount = formatAmount(earning.getAmount());
                    String propName = earning.getProperty() != null
                            ? (earning.getProperty().getOriginalPropertyName() != null
                                && !earning.getProperty().getOriginalPropertyName().isBlank()
                                    ? earning.getProperty().getOriginalPropertyName()
                                    : earning.getProperty().getTitle())
                            : "a booking";
                    notifySafely(earning.getEarnerUser().getId(),
                            "EARNING_UNLOCKED",
                            "Earning unlocked",
                            "Rs. " + amount + " from " + propName
                                    + " has moved from Locked to Available balance.",
                            "EARNING",
                            earning.getId());
                }
            }
        } catch (Exception ex) {
            log.error("Failed unlock notification check for bookingId={} ({})",
                    bookingId, ex.getClass().getSimpleName());
        }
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
