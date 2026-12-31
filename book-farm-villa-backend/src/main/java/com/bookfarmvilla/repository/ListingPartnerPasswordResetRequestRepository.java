package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.ListingPartnerPasswordResetRequest;
import com.bookfarmvilla.entity.enums.PasswordResetRequestStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ListingPartnerPasswordResetRequestRepository
        extends JpaRepository<ListingPartnerPasswordResetRequest, String> {

    Optional<ListingPartnerPasswordResetRequest> findByUser_IdAndStatus(
            String userId, PasswordResetRequestStatus status);

    @Query("select r from ListingPartnerPasswordResetRequest r "
            + "join fetch r.user u "
            + "left join fetch r.processedByUser pb "
            + "where r.status = :status "
            + "order by r.requestedAt desc")
    List<ListingPartnerPasswordResetRequest> findByStatusWithUsers(
            @Param("status") PasswordResetRequestStatus status);

    @Query("select r from ListingPartnerPasswordResetRequest r "
            + "join fetch r.user u "
            + "left join fetch r.processedByUser pb "
            + "order by r.requestedAt desc")
    List<ListingPartnerPasswordResetRequest> findAllWithUsers();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ListingPartnerPasswordResetRequest r "
            + "join fetch r.user u "
            + "where r.id = :id")
    Optional<ListingPartnerPasswordResetRequest> findByIdForUpdate(@Param("id") String id);
}
