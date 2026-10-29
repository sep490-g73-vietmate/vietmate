package com.vietmate.account.repository;

import com.vietmate.account.entity.UserSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserSettingsRepository extends JpaRepository<UserSettings, Long> {

    Optional<UserSettings> findByUserId(Long userId);

    Optional<UserSettings> findByUserEmail(String email);

    boolean existsByUserId(Long userId);
}

