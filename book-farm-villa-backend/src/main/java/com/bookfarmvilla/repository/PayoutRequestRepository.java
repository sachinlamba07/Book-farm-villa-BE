package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.PayoutRequest;
import com.bookfarmvilla.entity.enums.PayoutSource;
import com.bookfarmvilla.entity.enums.PayoutStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PayoutRequestRepository extends JpaRepository<PayoutRequest, String> {

    /** Own payout requests only, newest first. */
    @Query("select payout from PayoutRequest payout "
            + "where payout.user.id = :userId order by payout.createdAt desc")
    Page<PayoutRequest> findByUserId(@Param("userId") String userId, Pageable pageable);

    /** Own payout requests filtered by wallet source (LISTING / PROMO), newest first. */
    @Query("select payout from PayoutRequest payout "
            + "where payout.user.id = :userId and payout.source = :source order by payout.createdAt desc")
    Page<PayoutRequest> findByUserIdAndSource(
            @Param("userId") String userId,
            @Param("source") PayoutSource source,
            Pageable pageable);

    /** Own LISTING payout requests including legacy NULL-source rows, newest first. */
    @Query("select payout from PayoutRequest payout "
            + "where payout.user.id = :userId "
            + "and (payout.source = com.bookfarmvilla.entity.enums.PayoutSource.LISTING or payout.source is null) "
            + "order by payout.createdAt desc")
    Page<PayoutRequest> findByUserIdForListing(
            @Param("userId") String userId,
            Pageable pageable);

    /** All own payout requests, for balance computation. */
    @Query("select payout from PayoutRequest payout "
            + "where payout.user.id = :userId order by payout.createdAt desc")
    List<PayoutRequest> findByUserId(@Param("userId") String userId);

    /** Admin queue, newest first; user fetched for the admin DTO. */
    @Query(value = "select payout from PayoutRequest payout join fetch payout.user "
            + "order by payout.createdAt desc",
            countQuery = "select count(payout) from PayoutRequest payout")
    Page<PayoutRequest> findAllForAdmin(Pageable pageable);

    @Query(value = "select payout from PayoutRequest payout join fetch payout.user "
            + "where payout.status = :status order by payout.createdAt desc",
            countQuery = "select count(payout) from PayoutRequest payout "
                    + "where payout.status = :status")
    Page<PayoutRequest> findByStatusForAdmin(@Param("status") PayoutStatus status, Pageable pageable);

    @Query(value = "select payout from PayoutRequest payout join fetch payout.user "
            + "where payout.source = :source order by payout.createdAt desc",
            countQuery = "select count(payout) from PayoutRequest payout "
                    + "where payout.source = :source")
    Page<PayoutRequest> findBySourceForAdmin(@Param("source") PayoutSource source, Pageable pageable);

    @Query(value = "select payout from PayoutRequest payout join fetch payout.user "
            + "where payout.status = :status and payout.source = :source order by payout.createdAt desc",
            countQuery = "select count(payout) from PayoutRequest payout "
                    + "where payout.status = :status and payout.source = :source")
    Page<PayoutRequest> findByStatusAndSourceForAdmin(
            @Param("status") PayoutStatus status,
            @Param("source") PayoutSource source,
            Pageable pageable);

    /** Row lock so two admins cannot process the same payout at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select payout from PayoutRequest payout where payout.id = :id")
    Optional<PayoutRequest> findByIdForUpdate(@Param("id") String id);
}
