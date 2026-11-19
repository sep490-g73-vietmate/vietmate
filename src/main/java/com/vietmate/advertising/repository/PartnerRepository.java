package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.Partner;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PartnerRepository extends JpaRepository<Partner, Long> {

    /** At most one partner profile per user (uk_partners_user). */
    Optional<Partner> findByUserId(Long userId);
}
