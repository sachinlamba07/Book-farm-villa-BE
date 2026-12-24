package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.CreatorCoupon;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface CreatorCouponRepository extends JpaRepository<CreatorCoupon, String> {

    /** Codes are stored normalized to upper case. */
    Optional<CreatorCoupon> findByCode(String code);

    boolean existsByCode(String code);

    @Query(value = "select coupon from CreatorCoupon coupon order by coupon.createdAt desc",
            countQuery = "select count(coupon) from CreatorCoupon coupon")
    Page<CreatorCoupon> findAllForAdmin(Pageable pageable);
}
