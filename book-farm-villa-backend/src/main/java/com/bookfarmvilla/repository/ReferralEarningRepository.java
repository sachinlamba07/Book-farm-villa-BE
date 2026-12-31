package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ReferralEarningRepository extends JpaRepository<ReferralEarning, String> {

    /** Idempotency check for MobileReferralService.recordBookingEarning. */
    boolean existsByBooking_IdAndSourceType(String bookingId, ReferralEarningSource sourceType);

    /** All own earnings, for summary/balance computation (scale is small). */
    @Query("select earning from ReferralEarning earning "
            + "join fetch earning.booking booking "
            + "where earning.earnerUser.id = :earnerUserId order by earning.createdAt desc")
    List<ReferralEarning> findByEarnerUserId(@Param("earnerUserId") String earnerUserId);

    /** All earnings tied to one booking (checkout unlock adjustment). */
    @Query("select earning from ReferralEarning earning where earning.booking.id = :bookingId")
    List<ReferralEarning> findByBookingId(@Param("bookingId") String bookingId);

    /**
     * Referral earnings already created for one referred friend, used for
     * the first-booking-only rule (cancelled bookings are filtered out in
     * the service, so a cancelled first booking does not burn the slot).
     */
    @Query("select earning from ReferralEarning earning "
            + "join fetch earning.booking booking "
            + "where earning.sourceUser.id = :sourceUserId "
            + "and earning.sourceType = com.bookfarmvilla.entity.enums.ReferralEarningSource.REFERRAL")
    List<ReferralEarning> findReferralEarningsBySourceUserId(@Param("sourceUserId") String sourceUserId);

    /** Earnings that have not yet emitted an unlock notification. */
    @Query("select earning from ReferralEarning earning "
            + "join fetch earning.booking booking "
            + "left join fetch earning.property "
            + "join fetch earning.earnerUser "
            + "where earning.unlockNotified = false")
    List<ReferralEarning> findUnnotified();
}
