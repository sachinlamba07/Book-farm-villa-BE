package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.Booking;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.bookfarmvilla.entity.enums.BookingStatus;

public interface BookingRepository extends JpaRepository<Booking, String>, JpaSpecificationExecutor<Booking> {
    boolean existsByTransactionReference(String transactionReference);

    /** Mobile app: only the logged-in customer's own bookings. */
    @Query("select booking from Booking booking where booking.customerUser.id = :customerUserId order by booking.createdAt desc")
    Page<Booking> findByCustomerUserId(@Param("customerUserId") String customerUserId, Pageable pageable);

    /** Mobile Partner Mode: bookings only on properties owned by the logged-in partner. */
    @Query("select booking from Booking booking join booking.property property "
            + "where property.ownerUser.id = :ownerUserId order by booking.createdAt desc")
    Page<Booking> findByPropertyOwnerUserId(@Param("ownerUserId") String ownerUserId, Pageable pageable);

    /** Partner Mode action: own booking by id or booking number, else not found. */
    @Query("select booking from Booking booking join booking.property property "
            + "where (booking.id = :idOrNumber or booking.bookingNumber = :idOrNumber) "
            + "and property.ownerUser.id = :ownerUserId")
    Optional<Booking> findOwnByIdOrNumber(@Param("idOrNumber") String idOrNumber,
                                          @Param("ownerUserId") String ownerUserId);

    /**
     * Auto-complete: confirmed bookings checked in at or before the
     * cutoff whose partner never tapped Check-out.
     */
    List<Booking> findByStatusAndPartnerCheckinAtLessThanEqualAndPartnerCheckoutAtIsNull(
            BookingStatus status, java.time.Instant cutoff);

    /**
     * Auto-complete candidates (36-hour rule): confirmed bookings whose
     * check-in (or booking) date is on/before the cutoff date and whose
     * partner never tapped Check-out. Exact 36-hour moment is checked
     * in the service from the scheduled check-in time.
     */
    @Query("select booking from Booking booking where booking.status = :status "
            + "and booking.partnerCheckoutAt is null "
            + "and coalesce(booking.checkInDate, booking.bookingDate) <= :cutoffDate")
    List<Booking> findAutoCompleteCandidates(@Param("status") BookingStatus status,
                                             @Param("cutoffDate") java.time.LocalDate cutoffDate);

    /** BFV Listing Partner app: bookings only on properties they listed. */
    @Query("select booking from Booking booking join booking.property property "
            + "where property.listingReferrerUser.id = :listingReferrerUserId "
            + "order by booking.bookingDate desc, booking.createdAt desc")
    List<Booking> findByPropertyListingReferrerUserId(
            @Param("listingReferrerUserId") String listingReferrerUserId);

    /** Mobile app: a booking only if it belongs to the logged-in customer. */
    @Query("select booking from Booking booking where booking.id = :id and booking.customerUser.id = :customerUserId")
    Optional<Booking> findByIdAndCustomerUserId(@Param("id") String id,
                                                @Param("customerUserId") String customerUserId);

    /**
     * Mobile Refer &amp; Earn: has this customer already had a confirmed or
     * completed booking (other than the given one)? Used for the
     * first-booking-only referral rule and to block applying a referral
     * code after already booking.
     */
    boolean existsByCustomerUser_IdAndIdNotAndStatusIn(String customerUserId, String bookingId,
                                                      Collection<BookingStatus> statuses);

    boolean existsByCustomerUser_IdAndStatusIn(String customerUserId,
                                              Collection<BookingStatus> statuses);

    /**
     * Calendar booked-date blocking: candidate bookings for one property
     * that may overlap the inclusive window [from, to]. Deliberately broad -
     * admin bookings may carry only a bookingDate, and same-day bookings may
     * have checkOutDate = checkInDate - so PropertyAvailabilityService
     * normalizes each booking to its occupied nights and filters exactly.
     */
    @Query("select booking from Booking booking where booking.property.id = :propertyId "
            + "and booking.status in :statuses "
            + "and coalesce(booking.checkInDate, booking.bookingDate) <= :to "
            + "and (booking.checkOutDate > :from or booking.checkInDate >= :from "
            + "or booking.bookingDate >= :from) "
            + "order by coalesce(booking.checkInDate, booking.bookingDate)")
    java.util.List<Booking> findBlockingBookings(@Param("propertyId") String propertyId,
                                                 @Param("statuses") Collection<BookingStatus> statuses,
                                                 @Param("from") java.time.LocalDate from,
                                                 @Param("to") java.time.LocalDate to);
}
