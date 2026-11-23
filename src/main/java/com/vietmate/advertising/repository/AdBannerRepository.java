package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface AdBannerRepository extends JpaRepository<AdBanner, Long> {

    List<AdBanner> findByCampaignIdOrderByIdAsc(Long campaignId);

    List<AdBanner> findByCampaignIdInAndStatus(Collection<Long> campaignIds, AdEnums.BannerStatus status);

    long countByCampaignIdAndStatusNot(Long campaignId, AdEnums.BannerStatus status);

    long countByCampaignIdAndStatusIn(Long campaignId, Collection<AdEnums.BannerStatus> statuses);

    /** UC145 queue: new banners and edits of approved banners, oldest first. */
    @Query("select b from AdBanner b where b.status = com.vietmate.advertising.entity.AdEnums.BannerStatus.PENDING "
            + "or (b.status = com.vietmate.advertising.entity.AdEnums.BannerStatus.APPROVED and b.hasPendingChange = true) "
            + "order by b.id asc")
    List<AdBanner> reviewQueue();

    @Query("select count(b) from AdBanner b where b.status = com.vietmate.advertising.entity.AdEnums.BannerStatus.PENDING "
            + "or (b.status = com.vietmate.advertising.entity.AdEnums.BannerStatus.APPROVED and b.hasPendingChange = true)")
    long countReviewQueue();
}
