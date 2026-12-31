package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.SpecialPricingScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "special_pricing_rules")
@Getter
@Setter
@NoArgsConstructor
public class SpecialPricingRule extends BaseEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "start_night_date", nullable = false)
    private LocalDate startNightDate;

    @Column(name = "end_night_date", nullable = false)
    private LocalDate endNightDate;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal percentage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SpecialPricingScope scope;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "special_pricing_rule_properties",
            joinColumns = @JoinColumn(name = "rule_id"),
            inverseJoinColumns = @JoinColumn(name = "property_id")
    )
    @BatchSize(size = 50)
    private Set<Property> properties = new HashSet<>();
}
