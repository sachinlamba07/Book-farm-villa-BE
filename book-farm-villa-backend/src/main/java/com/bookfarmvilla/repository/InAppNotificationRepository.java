package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.InAppNotification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface InAppNotificationRepository extends JpaRepository<InAppNotification, String> {

    List<InAppNotification> findByUser_IdOrderByCreatedAtDesc(String userId);

    Optional<InAppNotification> findByIdAndUser_Id(String id, String userId);

    long countByUser_IdAndReadFalse(String userId);

    boolean existsByUser_IdAndTypeAndTargetTypeAndTargetId(
            String userId, String type, String targetType, String targetId);

    @Modifying
    @Query("update InAppNotification n set n.read = true, n.readAt = :readAt, n.modifiedAt = :readAt "
            + "where n.user.id = :userId and n.read = false")
    int markAllReadForUser(@Param("userId") String userId, @Param("readAt") Instant readAt);
}
