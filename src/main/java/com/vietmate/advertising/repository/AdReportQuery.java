package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdBanner;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Read-only rows of the Admin advertising pages and the revenue report (SCR-51 – SCR-54, UC150). */
public interface AdReportQuery extends Repository<AdBanner, Long> {

    interface ReviewRow {
        Long getId();
        String getBusinessName();
        String getPlacement();
        String getTargetProvince();
        String getStatus();
        String getTitle();
        String getTargetUrl();
        BigDecimal getCap();
        Boolean getChange();
        String getPendingTitle();
        String getPendingTargetUrl();
        String getPendingImagePath();
        LocalDateTime getCreatedAt();
    }

    interface PaymentRow {
        Long getId();
        String getBusinessName();
        String getTitle();
        Integer getCycleNo();
        BigDecimal getStatementTotal();
        String getStatementStatus();
        LocalDateTime getDueAt();
        BigDecimal getAmount();
        String getBankReference();
        LocalDateTime getTransferredAt();
        String getReceiptImagePath();
    }

    interface RunningRow {
        Long getId();
        String getBusinessName();
        String getPlacement();
        String getStatus();
        String getTitle();
        BigDecimal getFixedFee();
        BigDecimal getCpcPrice();
        BigDecimal getCap();
        Integer getCycleNo();
        LocalDateTime getCycleEnd();
        Integer getValidClicks();
        BigDecimal getCpcAmount();
    }

    interface MonthRow {
        String getMonth();
        BigDecimal getFixedFee();
        BigDecimal getCpc();
        BigDecimal getTotal();
    }

    interface DebtRow {
        Long getId();
        String getBusinessName();
        String getTitle();
        Integer getCycleNo();
        BigDecimal getTotal();
        LocalDateTime getDueAt();
        String getStatus();
    }

    interface PlacementRow {
        String getPlacement();
        Long getImpressions();
        Long getClicks();
        Long getValidClicks();
    }

    @Query(value = """
            SELECT b.id AS id, p.business_name AS businessName, b.placement AS placement, b.target_province AS targetProvince,
                   b.status AS status, b.title AS title, b.target_url AS targetUrl, b.cpc_cap_per_cycle AS cap,
                   b.has_pending_change AS `change`, b.pending_title AS pendingTitle,
                   b.pending_target_url AS pendingTargetUrl, b.pending_image_path AS pendingImagePath,
                   b.created_at AS createdAt
            FROM ad_banners b JOIN partners p ON p.id = b.partner_id
            WHERE b.status = 'PENDING' OR (b.has_pending_change = TRUE AND b.status IN ('RUNNING', 'PAUSED'))
            ORDER BY b.created_at
            """, nativeQuery = true)
    List<ReviewRow> bannersToReview();

    @Query(value = """
            SELECT y.id AS id, p.business_name AS businessName, b.title AS title, s.cycle_no AS cycleNo,
                   s.total_amount AS statementTotal, s.status AS statementStatus, s.due_at AS dueAt,
                   y.amount AS amount, y.bank_reference AS bankReference, y.transferred_at AS transferredAt,
                   y.receipt_image_path AS receiptImagePath
            FROM ad_payments y
            JOIN ad_statements s ON s.id = y.statement_id
            JOIN ad_banners b ON b.id = s.banner_id
            JOIN partners p ON p.id = b.partner_id
            WHERE y.status = 'PENDING'
            ORDER BY y.created_at
            """, nativeQuery = true)
    List<PaymentRow> paymentsToReview();

    @Query(value = """
            SELECT b.id AS id, p.business_name AS businessName, b.placement AS placement, b.status AS status,
                   b.title AS title, b.fixed_fee AS fixedFee, b.cpc_price AS cpcPrice, b.cpc_cap_per_cycle AS cap,
                   s.cycle_no AS cycleNo, s.cycle_end AS cycleEnd, s.valid_clicks AS validClicks, s.cpc_amount AS cpcAmount
            FROM ad_banners b
            JOIN partners p ON p.id = b.partner_id
            LEFT JOIN ad_statements s ON s.banner_id = b.id AND s.status = 'OPEN'
            WHERE b.status IN ('RUNNING', 'PAUSED')
            ORDER BY b.placement, b.approved_at
            """, nativeQuery = true)
    List<RunningRow> runningBanners();

    /** Issued revenue: closed statements, in the month their cycle ended. */
    @Query(value = """
            SELECT DATE_FORMAT(cycle_end, '%Y-%m') AS month, SUM(fixed_fee) AS fixedFee, SUM(cpc_amount) AS cpc, SUM(total_amount) AS total
            FROM ad_statements
            WHERE status <> 'OPEN' AND cycle_end >= :from
            GROUP BY DATE_FORMAT(cycle_end, '%Y-%m')
            """, nativeQuery = true)
    List<MonthRow> issuedByMonth(@Param("from") LocalDateTime from);

    /** Collected revenue: payments the Admin approved, in the month of the approval. */
    @Query(value = """
            SELECT DATE_FORMAT(y.reviewed_at, '%Y-%m') AS month, SUM(s.fixed_fee) AS fixedFee, SUM(s.cpc_amount) AS cpc, SUM(y.amount) AS total
            FROM ad_payments y JOIN ad_statements s ON s.id = y.statement_id
            WHERE y.status = 'APPROVED' AND y.reviewed_at >= :from
            GROUP BY DATE_FORMAT(y.reviewed_at, '%Y-%m')
            """, nativeQuery = true)
    List<MonthRow> collectedByMonth(@Param("from") LocalDateTime from);

    @Query(value = """
            SELECT s.id AS id, p.business_name AS businessName, b.title AS title, s.cycle_no AS cycleNo,
                   s.total_amount AS total, s.due_at AS dueAt, s.status AS status
            FROM ad_statements s
            JOIN ad_banners b ON b.id = s.banner_id
            JOIN partners p ON p.id = b.partner_id
            WHERE s.status IN ('UNPAID', 'OVERDUE')
            ORDER BY s.due_at
            """, nativeQuery = true)
    List<DebtRow> debts();

    @Query(value = "SELECT COALESCE(SUM(total_amount), 0) FROM ad_statements WHERE status = 'OPEN'", nativeQuery = true)
    BigDecimal runningEstimate();

    @Query(value = """
            SELECT b.placement AS placement, COALESCE(SUM(d.impressions), 0) AS impressions,
                   COALESCE(SUM(d.clicks), 0) AS clicks, COALESCE(SUM(d.valid_clicks), 0) AS validClicks
            FROM ad_daily_stats d JOIN ad_banners b ON b.id = d.banner_id
            WHERE d.stat_date >= :from
            GROUP BY b.placement
            ORDER BY b.placement
            """, nativeQuery = true)
    List<PlacementRow> placementStats(@Param("from") LocalDate from);

    @Query(value = "SELECT COUNT(*) FROM ad_banners WHERE status = 'PENDING' OR (has_pending_change = TRUE AND status IN ('RUNNING', 'PAUSED'))", nativeQuery = true)
    long countBannersToReview();

    @Query(value = "SELECT COUNT(*) FROM ad_payments WHERE status = 'PENDING'", nativeQuery = true)
    long countPaymentsToReview();

    @Query(value = "SELECT COUNT(*) FROM ad_statements WHERE status = 'OVERDUE'", nativeQuery = true)
    long countOverdue();
}
