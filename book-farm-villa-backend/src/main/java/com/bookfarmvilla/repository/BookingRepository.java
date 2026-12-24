package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.Booking;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, String>, JpaSpecificationExecutor<Booking> {
    boolean existsByTransactionReference(String transactionReference);

    /** Mobile app: only the logged-in customer's own bookings. */
    @Query("select booking from Booking booking where booking.customerUser.id = :customerUserId order by booking.createdAt desc")
    Page<Booking> findByCustomerUserId(@Param("customerUserId") String customerUserId, Pageable pageable);

    /** Mobile Partner Mode: bookings only on properties owned by the logged-in partner. */
    @Query("select booking from Booking booking join booking.property property "
            + "where property.ownerUser.id = :ownerUserId order by booking.createdAt desc")
    Page<Booking> findByPropertyOwnerUserId(@Param("ownerUserId") String ownerUserId, Pageable pageable);

    /** Mobile app: a booking only if it belongs to the logged-in customer. */
    @Query("select booking from Booking booking where booking.id = :id and booking.customerUser.id = :customerUserId")
    Optional<Booking> findByIdAndCustomerUserId(@Param("id") String id,
                                                @Param("customerUserId") String customerUserId);
}
