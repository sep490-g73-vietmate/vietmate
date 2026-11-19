package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AdBannerRepository extends JpaRepository<AdBanner, Long> {

    long countByPlacementAndStatus(AdEnums.Placement placement, AdEnums.BannerStatus status);

    /** RUNNING banners on one side in one province / city; a null province counts the nationwide banners (UC145). */
    @Query("select count(b) from AdBanner b where b.placement = :placement and b.status = com.vietmate.advertising.entity.AdEnums.BannerStatus.RUNNING "
            + "and ((:province is null and b.targetProvince is null) or b.targetProvince = :province)")
    long countRunningIn(@Param("placement") AdEnums.Placement placement, @Param("province") String province);

    List<AdBanner> findByPartnerIdAndStatus(Long partnerId, AdEnums.BannerStatus status);

    /** UC137: the partner's banners, newest first. */
    List<AdBanner> findByPartnerIdOrderByIdDesc(Long partnerId);
}
