package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.WaitlistStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * A customer waiting for one booked date on one property to open up
 * (cancel-date waitlist, new table {@code date_waitlist_entries}).
 *
 * One entry per user + property + date (unique constraint), so joining
 * twice is idempotent. Phase 1 has no automatic push: when a booking is
 * cancelled the team reads the admin waitlist and informs the customer
 * manually, then marks the entry NOTIFIED.
 * TODO: once the Firebase server setting is in place, send the push from
 * PushNotificationService when the date frees up.
 */
@Entity
@Table(name = "date_waitlist_entries",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_date_waitlist_user_property_date",
                columnNames = {"user_id", "property_id", "waitlist_date"}))
@Getter
@Setter
@NoArgsConstructor
public class DateWaitlistEntry extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id", nullable = false)
    private Property property;

    /** The booked night the customer wants (check-in date). */
    @Column(name = "waitlist_date", nullable = false)
    private LocalDate waitlistDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private WaitlistStatus status = WaitlistStatus.WAITING;
}
