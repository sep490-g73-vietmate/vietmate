package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdCampaign;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Daily statistics (ad_daily_stats) and the read-only figures of the partner and Admin reports (UC140, UC150, BR-33). */
public interface AdStatsQuery extends Repository<AdCampaign, Long> {

    interface DayRow {
        LocalDate getDay();
        Long getImpressions();
        Long getClicks();
        Long getValidClicks();
        BigDecimal getSpend();
    }

    interface BannerRow {
        Long getBannerId();
        Long getImpressions();
        Long getClicks();
        Long getValidClicks();
        BigDecimal getSpend();
    }

    interface ReasonRow {
        String getReason();
        Long getClicks();
    }

    interface MonthRow {
        String getMonth();
        BigDecimal getAmount();
    }

    interface GroupRow {
        String getPlacement();
        String getProvince();
        Long getValidClicks();
        BigDecimal getRevenue();
    }

    interface SlotRow {
        String getPlacement();
        String getProvince();
        Long getCampaigns();
    }

    interface PartnerRow {
        Long getId();
        Long getCampaigns();
        Long getActiveCampaigns();
        BigDecimal getSpent();
    }

    @Modifying
    @Query(value = """
            INSERT INTO ad_daily_stats (campaign_id, banner_id, stat_date, impressions) VALUES (:campaignId, :bannerId, :day, 1)
            ON DUPLICATE KEY UPDATE impressions = impressions + 1
            """, nativeQuery = true)
    int addImpression(@Param("campaignId") Long campaignId, @Param("bannerId") Long bannerId, @Param("day") LocalDate day);

    @Modifying
    @Query(value = """
            INSERT INTO ad_daily_stats (campaign_id, banner_id, stat_date, clicks, valid_clicks, spend)
            VALUES (:campaignId, :bannerId, :day, 1, :valid, :spend)
            ON DUPLICATE KEY UPDATE clicks = clicks + 1, valid_clicks = valid_clicks + :valid, spend = spend + :spend
            """, nativeQuery = true)
    int addClick(@Param("campaignId") Long campaignId, @Param("bannerId") Long bannerId, @Param("day") LocalDate day,
                 @Param("valid") int valid, @Param("spend") BigDecimal spend);

    @Query(value = """
            SELECT stat_date AS day, SUM(impressions) AS impressions, SUM(clicks) AS clicks,
                   SUM(valid_clicks) AS validClicks, SUM(spend) AS spend
            FROM ad_daily_stats WHERE campaign_id = :campaignId AND stat_date >= :from
            GROUP BY stat_date ORDER BY stat_date DESC
            """, nativeQuery = true)
    List<DayRow> campaignDays(@Param("campaignId") Long campaignId, @Param("from") LocalDate from);

    @Query(value = """
            SELECT banner_id AS bannerId, SUM(impressions) AS impressions, SUM(clicks) AS clicks,
                   SUM(valid_clicks) AS validClicks, SUM(spend) AS spend
            FROM ad_daily_stats WHERE campaign_id = :campaignId AND stat_date >= :from
            GROUP BY banner_id
            """, nativeQuery = true)
    List<BannerRow> campaignBanners(@Param("campaignId") Long campaignId, @Param("from") LocalDate from);

    @Query(value = """
            SELECT invalid_reason AS reason, COUNT(*) AS clicks FROM ad_clicks
            WHERE campaign_id = :campaignId AND is_valid = FALSE AND clicked_at >= :from
            GROUP BY invalid_reason ORDER BY clicks DESC
            """, nativeQuery = true)
    List<ReasonRow> invalidReasons(@Param("campaignId") Long campaignId, @Param("from") LocalDateTime from);

    // ------------------------------------------------------------------ Admin report (UC150, BR-33)

    /** Recognised revenue before refunds: click charges per month. */
    @Query(value = """
            SELECT DATE_FORMAT(created_at, '%Y-%m') AS month, -SUM(amount) AS amount FROM ad_wallet_transactions
            WHERE type = 'CLICK_CHARGE' AND created_at >= :from GROUP BY DATE_FORMAT(created_at, '%Y-%m')
            """, nativeQuery = true)
    List<MonthRow> chargesByMonth(@Param("from") LocalDateTime from);

    /** Refunds: positive adjustments per month. */
    @Query(value = """
            SELECT DATE_FORMAT(created_at, '%Y-%m') AS month, SUM(amount) AS amount FROM ad_wallet_transactions
            WHERE type = 'ADJUSTMENT' AND amount > 0 AND created_at >= :from GROUP BY DATE_FORMAT(created_at, '%Y-%m')
            """, nativeQuery = true)
    List<MonthRow> refundsByMonth(@Param("from") LocalDateTime from);

    /** Money received: approved top-ups per month of approval. */
    @Query(value = """
            SELECT DATE_FORMAT(reviewed_at, '%Y-%m') AS month, SUM(received_amount) AS amount FROM ad_topups
            WHERE status = 'APPROVED' AND reviewed_at >= :from GROUP BY DATE_FORMAT(reviewed_at, '%Y-%m')
            """, nativeQuery = true)
    List<MonthRow> receivedByMonth(@Param("from") LocalDateTime from);

    @Query(value = """
            SELECT c.placement AS placement, c.target_province AS province, COUNT(*) AS validClicks, SUM(k.charged_amount) AS revenue
            FROM ad_clicks k JOIN ad_campaigns c ON c.id = k.campaign_id
            WHERE k.is_valid = TRUE AND k.clicked_at >= :from
            GROUP BY c.placement, c.target_province ORDER BY revenue DESC
            """, nativeQuery = true)
    List<GroupRow> revenueByGroup(@Param("from") LocalDateTime from);

    @Query(value = "SELECT COUNT(*) FROM ad_clicks WHERE clicked_at >= :from", nativeQuery = true)
    long countClicks(@Param("from") LocalDateTime from);

    @Query(value = "SELECT COUNT(*) FROM ad_clicks WHERE is_valid = FALSE AND clicked_at >= :from", nativeQuery = true)
    long countInvalidClicks(@Param("from") LocalDateTime from);

    @Query(value = """
            SELECT invalid_reason AS reason, COUNT(*) AS clicks FROM ad_clicks
            WHERE is_valid = FALSE AND clicked_at >= :from GROUP BY invalid_reason ORDER BY clicks DESC
            """, nativeQuery = true)
    List<ReasonRow> allInvalidReasons(@Param("from") LocalDateTime from);

    /** Slot use: ACTIVE campaigns per position and province / city (5 slots each, BR-30). */
    @Query(value = """
            SELECT placement AS placement, target_province AS province, COUNT(*) AS campaigns FROM ad_campaigns
            WHERE status = 'ACTIVE' GROUP BY placement, target_province ORDER BY placement, target_province
            """, nativeQuery = true)
    List<SlotRow> activeSlots();

    /** Average waiting time in hours of the items still waiting for the Admin (target 24 hours). */
    @Query(value = """
            SELECT AVG(TIMESTAMPDIFF(MINUTE, COALESCE(updated_at, created_at), :now)) / 60 FROM ad_banners
            WHERE status = 'PENDING' OR (status = 'APPROVED' AND has_pending_change = TRUE)
            """, nativeQuery = true)
    Double bannerWaitHours(@Param("now") LocalDateTime now);

    @Query(value = """
            SELECT AVG(TIMESTAMPDIFF(MINUTE, reported_at, :now)) / 60 FROM ad_topups
            WHERE status = 'PENDING' AND reported_at IS NOT NULL
            """, nativeQuery = true)
    Double topUpWaitHours(@Param("now") LocalDateTime now);

    /** UC151: campaigns and spending of every partner. */
    @Query(value = """
            SELECT p.id AS id,
                   (SELECT COUNT(*) FROM ad_campaigns c WHERE c.partner_id = p.id) AS campaigns,
                   (SELECT COUNT(*) FROM ad_campaigns c WHERE c.partner_id = p.id AND c.status = 'ACTIVE') AS activeCampaigns,
                   (SELECT COALESCE(-SUM(t.amount), 0) FROM ad_wallet_transactions t WHERE t.partner_id = p.id AND t.type = 'CLICK_CHARGE') AS spent
            FROM partners p
            """, nativeQuery = true)
    List<PartnerRow> partnerFigures();
}
