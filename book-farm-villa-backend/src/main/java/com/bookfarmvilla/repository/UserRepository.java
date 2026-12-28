package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.Role;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, String> {
    Optional<User> findByEmail(String email);

    /** Admin listing-partner account list (role LISTING_PARTNER). */
    List<User> findByRoleOrderByCreatedAtDesc(Role role);

    /** Listing partner sign-ups waiting for admin approval. */
    List<User> findByRoleAndListingApprovalStatusOrderByCreatedAtDesc(
            Role role, String listingApprovalStatus);
    Optional<User> findByPhone(String phone);

    /** Same mobile stored in another format (+91 / 91 prefix) by an older flow. */
    Optional<User> findFirstByPhoneInOrderByCreatedAtAsc(java.util.Collection<String> phones);
    boolean existsByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.email = :email")
    Optional<User> findByEmailForUpdate(@Param("email") String email);

    /**
     * Row lock used to serialize a partner's payout requests, so two
     * simultaneous requests cannot both pass the available-balance check
     * and overdraw.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") String id);
}
