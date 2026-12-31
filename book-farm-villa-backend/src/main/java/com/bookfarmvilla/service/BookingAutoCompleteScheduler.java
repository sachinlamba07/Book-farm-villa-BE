package com.bookfarmvilla.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Hourly: completes confirmed bookings whose partner tapped Check-in
 * and never tapped Check-out, once booking date + 36 hours
 * has passed (Nitin rule, 29 Dec), which
 * also opens the partner locked 10% and referral/creator/listing
 * earnings on those bookings. The same completion also runs lazily
 * when a partner lists bookings, so a missed run is not fatal.
 */
@Component
public class BookingAutoCompleteScheduler {

    private static final Logger log = LoggerFactory.getLogger(BookingAutoCompleteScheduler.class);

    private final MobilePartnerService mobilePartnerService;
    private InAppNotificationService inAppNotificationService;

    public BookingAutoCompleteScheduler(MobilePartnerService mobilePartnerService) {
        this.mobilePartnerService = mobilePartnerService;
    }

    @Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }

    @Scheduled(fixedDelay = 3_600_000L, initialDelay = 60_000L)
    public void completeCheckedInBookings() {
        int completed = mobilePartnerService.completeBookingsCheckedInOver24Hours();
        if (completed > 0) {
            log.info("Auto-completed {} booking(s) past booking date + 36 hours", completed);
        }
        if (inAppNotificationService != null) {
            int unlocked = inAppNotificationService.notifyNewlyUnlockedEarnings();
            if (unlocked > 0) {
                log.info("Sent {} earning-unlocked in-app notification(s)", unlocked);
            }
        }
    }
}
