package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.DeviceToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, String> {
    Optional<DeviceToken> findByToken(String token);
    List<DeviceToken> findByUser_Id(String userId);
    void deleteByToken(String token);
}
