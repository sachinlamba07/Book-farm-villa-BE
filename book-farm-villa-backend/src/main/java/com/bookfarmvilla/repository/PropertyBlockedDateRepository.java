package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.PropertyBlockedDate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PropertyBlockedDateRepository extends JpaRepository<PropertyBlockedDate, String> {

    /** Blocked nights of one property inside the inclusive window, in order. */
    List<PropertyBlockedDate> findByProperty_IdAndBlockedDateBetweenOrderByBlockedDateAsc(
            String propertyId, LocalDate from, LocalDate to);

    /** Duplicate-block check: one row per property + date. */
    Optional<PropertyBlockedDate> findByProperty_IdAndBlockedDate(
            String propertyId, LocalDate blockedDate);

    /** Open (unblock) one date. Returns rows deleted (0 = was not blocked). */
    long deleteByProperty_IdAndBlockedDate(String propertyId, LocalDate blockedDate);
}
