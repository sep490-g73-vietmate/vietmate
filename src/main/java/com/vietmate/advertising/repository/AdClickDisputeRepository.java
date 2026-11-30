package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdClickDispute;
import com.vietmate.advertising.entity.AdEnums;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AdClickDisputeRepository extends JpaRepository<AdClickDispute, Long> {

    List<AdClickDispute> findByCampaignIdOrderByIdDesc(Long campaignId);

    List<AdClickDispute> findByStatusOrderByIdAsc(AdEnums.DisputeStatus status);

    List<AdClickDispute> findTop50ByStatusNotOrderByIdDesc(AdEnums.DisputeStatus status);

    long countByStatus(AdEnums.DisputeStatus status);

    boolean existsByCampaignIdAndStatus(Long campaignId, AdEnums.DisputeStatus status);
}
