package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.CouponRedemption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CouponRedemptionRepository extends JpaRepository<CouponRedemption, String> {

    boolean existsByCoupon_IdAndUser_Id(String couponId, String userId);

    @Query("select count(redemption) from CouponRedemption redemption "
            + "where redemption.coupon.id = :couponId")
    long countByCouponId(@Param("couponId") String couponId);

    @Query("select redemption from CouponRedemption redemption "
            + "join fetch redemption.coupon coupon left join fetch coupon.creatorUser "
            + "where redemption.booking.id = :bookingId")
    Optional<CouponRedemption> findByBookingId(@Param("bookingId") String bookingId);
}
