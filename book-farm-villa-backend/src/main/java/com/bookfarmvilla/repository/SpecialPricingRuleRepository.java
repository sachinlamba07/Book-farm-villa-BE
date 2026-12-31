package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.SpecialPricingRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SpecialPricingRuleRepository extends JpaRepository<SpecialPricingRule, String> {

    @Query("select distinct r from SpecialPricingRule r left join fetch r.properties order by r.startNightDate asc, r.percentage desc")
    List<SpecialPricingRule> findAllWithProperties();

    @Query("select distinct r from SpecialPricingRule r left join fetch r.properties where r.id = :id")
    Optional<SpecialPricingRule> findByIdWithProperties(@Param("id") String id);

    @Query("""
            select distinct r from SpecialPricingRule r
            left join fetch r.properties
            where r.active = true
              and r.startNightDate <= :endDate
              and r.endNightDate >= :startDate
            """)
    List<SpecialPricingRule> findActiveOverlapping(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
}
