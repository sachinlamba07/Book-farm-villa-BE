package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.CreatorCoupon;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CreatorCouponRepository extends JpaRepository<CreatorCoupon, String> {

    /** Codes are stored normalized to upper case. */
    Optional<CreatorCoupon> findByCode(String code);

    /** Row lock used during booking submission so coupon limit cannot be oversubscribed. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select coupon from CreatorCoupon coupon where upper(coupon.code) = upper(:code)")
    Optional<CreatorCoupon> findByCodeForUpdate(@Param("code") String code);

    boolean existsByCode(String code);

    boolean existsByCodeIgnoreCase(String code);

    Optional<CreatorCoupon> findByCreatorEmailIgnoreCase(String creatorEmail);

    Optional<CreatorCoupon> findByCreatorPhone(String creatorPhone);

    Optional<CreatorCoupon> findByCreatorUser_Id(String creatorUserId);

    @Query("select coupon from CreatorCoupon coupon left join fetch coupon.creatorUser "
            + "order by coupon.createdAt desc")
    List<CreatorCoupon> findAllWithCreatorOrderByCreatedAtDesc();

    @Query("select coupon from CreatorCoupon coupon left join fetch coupon.creatorUser "
            + "where coupon.id = :id")
    Optional<CreatorCoupon> findByIdWithCreator(@Param("id") String id);

    @Query(value = "select coupon from CreatorCoupon coupon order by coupon.createdAt desc",
            countQuery = "select count(coupon) from CreatorCoupon coupon")
    Page<CreatorCoupon> findAllForAdmin(Pageable pageable);
}
