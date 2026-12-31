package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.NotificationsListResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.InAppNotification;
import com.bookfarmvilla.entity.PartnerEarning;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.InAppNotificationRepository;
import com.bookfarmvilla.repository.PartnerEarningRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InAppNotificationServiceTest {

    @Mock
    private InAppNotificationRepository notificationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PartnerEarningRepository partnerEarningRepository;
    @Mock
    private ReferralEarningRepository referralEarningRepository;

    private Clock clock;
    private InAppNotificationService service;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.UTC);
        service = new InAppNotificationService(
                notificationRepository, userRepository,
                partnerEarningRepository, referralEarningRepository, clock);
    }

    @Test
    void listReturnsOnlyOwnNotificationsWithUnreadCount() {
        InAppNotification n = new InAppNotification();
        n.setId("n-1");
        n.setType("PAYOUT_PAID");
        n.setTitle("Payout paid");
        n.setBody("Rs. 500 paid.");
        n.setTargetType("PAYOUT");
        n.setTargetId("p-1");
        n.setRead(false);
        n.setCreatedAt(Instant.now(clock));

        when(notificationRepository.findByUser_IdOrderByCreatedAtDesc("u-1")).thenReturn(List.of(n));
        when(notificationRepository.countByUser_IdAndReadFalse("u-1")).thenReturn(1L);

        NotificationsListResponse res = service.listForUser("u-1");

        assertEquals(1L, res.unreadCount());
        assertEquals(1, res.notifications().size());
        assertEquals("n-1", res.notifications().get(0).id());
        assertEquals("PAYOUT_PAID", res.notifications().get(0).type());
    }

    @Test
    void cannotMarkAnotherUsersNotificationAsRead() {
        when(notificationRepository.findByIdAndUser_Id("n-other", "u-1"))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.markRead("u-1", "n-other"));
    }

    @Test
    void markReadUpdatesOwnNotificationAndReturnsUnreadCount() {
        InAppNotification n = new InAppNotification();
        n.setId("n-1");
        n.setRead(false);
        when(notificationRepository.findByIdAndUser_Id("n-1", "u-1")).thenReturn(Optional.of(n));
        when(notificationRepository.countByUser_IdAndReadFalse("u-1")).thenReturn(0L);

        Map<String, Object> res = service.markRead("u-1", "n-1");

        assertTrue(n.isRead());
        assertEquals(true, res.get("read"));
        assertEquals(0L, res.get("unreadCount"));
        verify(notificationRepository).save(n);
    }

    @Test
    void notifySafelySwallowsExceptionsSoParentFlowNeverFails() {
        when(userRepository.findById("u-1")).thenThrow(new RuntimeException("DB hiccup"));

        assertDoesNotThrow(() -> service.notifySafely(
                "u-1", "NEW_BOOKING", "New booking", "Body", "BOOKING", "b-1"));
    }

    @Test
    void notifyNewlyUnlockedEarningsFiresOncePerEarning() {
        User partner = new User();
        partner.setId("u-1");
        Booking booking = new Booking();
        booking.setId("b-1");
        booking.setStatus(BookingStatus.COMPLETED);
        booking.setPaymentStatus(PaymentStatus.PAID);
        booking.setPartnerCheckoutAt(Instant.now(clock).minusSeconds(60));

        PartnerEarning earning = new PartnerEarning();
        earning.setId("pe-1");
        earning.setBooking(booking);
        earning.setPartnerUser(partner);
        earning.setLockedAmount(new BigDecimal("1000.00"));
        earning.setLockedOpensAt(Instant.now(clock).minusSeconds(60));
        earning.setUnlockNotified(false);

        when(partnerEarningRepository.findUnnotified()).thenReturn(List.of(earning));
        when(referralEarningRepository.findUnnotified()).thenReturn(List.of());
        when(userRepository.findById("u-1")).thenReturn(Optional.of(partner));

        int sent = service.notifyNewlyUnlockedEarnings();

        assertEquals(1, sent);
        assertTrue(earning.isUnlockNotified());
        verify(notificationRepository).save(any(InAppNotification.class));
    }
}
