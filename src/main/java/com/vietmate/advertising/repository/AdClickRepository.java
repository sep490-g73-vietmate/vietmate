package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdClick;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface AdClickRepository extends JpaRepository<AdClick, Long> {

    /** DUPLICATE: a click of the same session on the same campaign in the last 30 minutes (BR-31). */
    boolean existsByCampaignIdAndSessionHashAndClickedAtAfter(Long campaignId, String sessionHash, LocalDateTime after);

    /** SUSPICIOUS: clicks from one address in the last hour (BR-31). */
    long countByIpHashAndClickedAtAfter(String ipHash, LocalDateTime after);

    /** Charges of a campaign in a period (BR-32: the refund cannot exceed them). */
    @Query("select coalesce(sum(c.chargedAmount), 0) from AdClick c where c.campaignId = :campaignId "
            + "and c.valid = true and c.clickedAt >= :from and c.clickedAt < :to")
    BigDecimal chargedBetween(@Param("campaignId") Long campaignId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** UC154: the click log of a disputed period, newest first. */
    List<AdClick> findByCampaignIdAndClickedAtGreaterThanEqualAndClickedAtLessThanOrderByClickedAtDesc(
            Long campaignId, LocalDateTime from, LocalDateTime to);
}
