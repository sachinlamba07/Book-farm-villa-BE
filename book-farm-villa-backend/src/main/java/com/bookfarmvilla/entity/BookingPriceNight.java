package com.bookfarmvilla.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "booking_price_nights")
@Getter
@Setter
@NoArgsConstructor
public class BookingPriceNight extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Column(name = "night_date", nullable = false)
    private LocalDate nightDate;

    @Column(name = "day_of_week", nullable = false, length = 16)
    private String dayOfWeek;

    @Column(name = "base_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal basePrice;

    @Column(name = "applied_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal appliedPercentage;

    /** JSON array string of reason labels, e.g. ["Christmas","Weekend"]. */
    @Column(name = "reasons", columnDefinition = "TEXT")
    private String reasons;

    @Column(name = "uplift_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal upliftAmount;

    @Column(name = "final_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal finalPrice;
}
