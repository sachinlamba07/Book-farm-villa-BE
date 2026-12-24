package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.ReferralProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ReferralProfileRepository extends JpaRepository<ReferralProfile, String> {

    @Query("select profile from ReferralProfile profile where profile.user.id = :userId")
    Optional<ReferralProfile> findByUserId(@Param("userId") String userId);

    Optional<ReferralProfile> findByCode(String code);

    boolean existsByCode(String code);
}
