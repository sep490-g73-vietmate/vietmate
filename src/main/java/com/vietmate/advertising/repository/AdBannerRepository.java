package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AdBannerRepository extends JpaRepository<AdBanner, Long> {

    long countByPlacementAndStatus(AdEnums.Placement placement, AdEnums.BannerStatus status);

    List<AdBanner> findByPartnerIdAndStatus(Long partnerId, AdEnums.BannerStatus status);
}
