package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.PricingSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PricingSettingsRepository extends JpaRepository<PricingSettings, String> {
}
