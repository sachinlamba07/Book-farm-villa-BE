package com.bookfarmvilla.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * One date the property owner has blocked from Partner Mode (venue closed
 * or given offline). New table {@code property_blocked_dates}; one row per
 * property + date. Customers never see who blocked it - the public
 * booked-dates API only merges the date into the unavailable nights.
 */
@Entity
@Table(name = "property_blocked_dates",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_property_blocked_date",
                columnNames = {"property_id", "blocked_date"}))
@Getter
@Setter
@NoArgsConstructor
public class PropertyBlockedDate extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id", nullable = false)
    private Property property;

    /** The blocked night (check-in date), same meaning as a booked night. */
    @Column(name = "blocked_date", nullable = false)
    private LocalDate blockedDate;
}
