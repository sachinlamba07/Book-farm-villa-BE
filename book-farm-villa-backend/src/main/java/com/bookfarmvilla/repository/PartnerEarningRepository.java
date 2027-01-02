package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.PartnerEarning;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PartnerEarningRepository extends JpaRepository<PartnerEarning, String> {

    /** Idempotency check for PartnerMoneyService.createForBooking. */
    @Query("select earning from PartnerEarning earning where earning.booking.id = :bookingId")
    Optional<PartnerEarning> findByBookingId(@Param("bookingId") String bookingId);

    /** Own earnings only, newest first. Booking/property fetched for the DTO. */
    @Query(value = "select earning from PartnerEarning earning "
            + "join fetch earning.booking booking left join fetch booking.property "
            + "where earning.partnerUser.id = :partnerUserId order by earning.createdAt desc",
            countQuery = "select count(earning) from PartnerEarning earning "
                    + "where earning.partnerUser.id = :partnerUserId")
    Page<PartnerEarning> findByPartnerUserId(@Param("partnerUserId") String partnerUserId, Pageable pageable);

    /** All own earnings, for balance computation (partner scale is small). */
    @Query("select earning from PartnerEarning earning "
            + "join fetch earning.booking booking "
            + "where earning.partnerUser.id = :partnerUserId order by earning.createdAt desc")
    List<PartnerEarning> findByPartnerUserId(@Param("partnerUserId") String partnerUserId);

    /** Earnings whose locked part has not yet emitted an unlock notification. */
    @Query("select earning from PartnerEarning earning "
            + "join fetch earning.booking booking "
            + "left join fetch booking.property property "
            + "left join fetch property.ownerUser "
            + "join fetch earning.partnerUser "
            + "where earning.unlockNotified = false")
    List<PartnerEarning> findUnnotified();

    /** Atomic claim so concurrent scheduler + checkout tap notify strictly once. */
    @org.springframework.data.jpa.repository.Modifying
    @Query("update PartnerEarning earning set earning.unlockNotified = true "
            + "where earning.id = :id and earning.unlockNotified = false")
    int claimUnlockNotification(@Param("id") String id);
}
