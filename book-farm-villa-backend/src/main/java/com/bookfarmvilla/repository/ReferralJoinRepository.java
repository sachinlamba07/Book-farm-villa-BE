package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.ReferralJoin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ReferralJoinRepository extends JpaRepository<ReferralJoin, String> {

    @Query("select joinRow from ReferralJoin joinRow "
            + "join fetch joinRow.referrerUser "
            + "where joinRow.referredUser.id = :referredUserId")
    Optional<ReferralJoin> findByReferredUserId(@Param("referredUserId") String referredUserId);

    @Query("select count(joinRow) from ReferralJoin joinRow "
            + "where joinRow.referrerUser.id = :referrerUserId")
    long countByReferrerUserId(@Param("referrerUserId") String referrerUserId);
}
