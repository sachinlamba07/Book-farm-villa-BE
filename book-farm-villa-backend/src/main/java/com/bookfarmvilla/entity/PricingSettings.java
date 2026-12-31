package com.bookfarmvilla.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "pricing_settings")
@Getter
@Setter
@NoArgsConstructor
public class PricingSettings extends BaseEntity {

    public static final String DEFAULT_ID = "DEFAULT";
    public static final BigDecimal DEFAULT_WEEKEND_PCT = new BigDecimal("30.00");
    public static final BigDecimal DEFAULT_ADVANCE_PCT = new BigDecimal("30.00");
    public static final BigDecimal DEFAULT_ADVANCE_ROUNDING = new BigDecimal("100.00");

    @Column(name = "default_weekend_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal defaultWeekendPercentage = DEFAULT_WEEKEND_PCT;

    @Column(name = "advance_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal advancePercentage = DEFAULT_ADVANCE_PCT;

    @Column(name = "advance_rounding", nullable = false, precision = 12, scale = 2)
    private BigDecimal advanceRounding = DEFAULT_ADVANCE_ROUNDING;

    @Column(name = "updated_by")
    private String updatedBy;
}
