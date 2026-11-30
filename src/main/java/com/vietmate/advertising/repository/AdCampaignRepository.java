package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface AdCampaignRepository extends JpaRepository<AdCampaign, Long> {

    /** UC137: the partner's campaigns, newest first. */
    List<AdCampaign> findByPartnerIdOrderByIdDesc(Long partnerId);

    List<AdCampaign> findByPartnerIdAndStatusIn(Long partnerId, Collection<AdEnums.CampaignStatus> statuses);

    List<AdCampaign> findByStatusInOrderByIdDesc(Collection<AdEnums.CampaignStatus> statuses);

    List<AdCampaign> findAllByOrderByIdDesc();

    /** ACTIVE campaigns of a position, in the order they were first approved: the slots go to the earliest (BR-30). */
    List<AdCampaign> findByPlacementAndStatusOrderByActivatedAtAscIdAsc(AdEnums.Placement placement, AdEnums.CampaignStatus status);

    /** JOB-08: a new advertising day. */
    @Modifying
    @Query("update AdCampaign c set c.spentToday = 0, c.spentDate = :today where c.spentDate is null or c.spentDate <> :today")
    int resetDailySpend(@Param("today") LocalDate today);

    /** JOB-10: campaigns that end within the next days. */
    List<AdCampaign> findByStatusAndEndDate(AdEnums.CampaignStatus status, LocalDate endDate);
}
