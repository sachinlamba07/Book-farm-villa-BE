package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.CouponRedemption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CouponRedemptionRepository extends JpaRepository<CouponRedemption, String> {

    boolean existsByCoupon_IdAndUser_Id(String couponId, String userId);

    boolean existsByCoupon_IdAndCustomerPhone(String couponId, String customerPhone);

    boolean existsByCoupon_IdAndCustomerEmailIgnoreCase(String couponId, String customerEmail);

    @Query("select count(redemption) from CouponRedemption redemption "
            + "where redemption.coupon.id = :couponId")
    long countByCouponId(@Param("couponId") String couponId);

    @Query("select redemption from CouponRedemption redemption "
            + "join fetch redemption.coupon coupon left join fetch coupon.creatorUser "
            + "where redemption.booking.id = :bookingId")
    Optional<CouponRedemption> findByBookingId(@Param("bookingId") String bookingId);

    @Query("select redemption from CouponRedemption redemption "
            + "left join fetch redemption.booking booking "
            + "left join fetch booking.property property "
            + "where redemption.coupon.id = :couponId "
            + "order by redemption.createdAt desc")
    List<CouponRedemption> findByCouponIdWithBookingAndProperty(@Param("couponId") String couponId);
}
