package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.PayoutDetails;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PayoutDetailsRepository extends JpaRepository<PayoutDetails, String> {

    @Query("select details from PayoutDetails details where details.user.id = :userId")
    Optional<PayoutDetails> findByUserId(@Param("userId") String userId);
}
