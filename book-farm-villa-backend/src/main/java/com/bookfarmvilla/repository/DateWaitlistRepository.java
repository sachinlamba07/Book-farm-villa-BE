package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.DateWaitlistEntry;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DateWaitlistRepository extends JpaRepository<DateWaitlistEntry, String> {

    /** Duplicate-join check: one entry per user + property + date. */
    @EntityGraph(attributePaths = {"user", "property"})
    Optional<DateWaitlistEntry> findByUser_IdAndProperty_IdAndWaitlistDate(
            String userId, String propertyId, LocalDate waitlistDate);

    /** Own entries only - per-login separation. */
    @EntityGraph(attributePaths = {"user", "property"})
    List<DateWaitlistEntry> findByUser_IdOrderByWaitlistDateAscCreatedAtAsc(String userId);

    /** An entry only if it belongs to the logged-in user (delete). */
    Optional<DateWaitlistEntry> findByIdAndUser_Id(String id, String userId);

    /** Admin list: soonest date first, earliest joiner first within a date. */
    @EntityGraph(attributePaths = {"user", "property"})
    List<DateWaitlistEntry> findAllByOrderByWaitlistDateAscCreatedAtAsc();
}
