package com.vietmate.advertising.dto;

import com.vietmate.advertising.repository.AdReportQuery;

import java.math.BigDecimal;
import java.util.List;

/** Data of the Admin advertising pages. */
public final class AdViews {

    private AdViews() {
    }

    /** What waits for the Admin; shown on the overview page. */
    public record Todo(long bannersToReview, long paymentsToReview, long overdueStatements) {
    }

    /** One month of the revenue table: issued = closed statements, collected = approved payments. */
    public record RevenueMonth(String month, BigDecimal issuedFixed, BigDecimal issuedCpc, BigDecimal issuedTotal,
                               BigDecimal collectedFixed, BigDecimal collectedCpc, BigDecimal collectedTotal) {
    }

    public record PlacementStat(String placement, long impressions, long clicks, long validClicks, String clickRate) {
    }

    public record RevenueReport(int months, List<RevenueMonth> rows, BigDecimal issuedTotal, BigDecimal collectedTotal,
                                BigDecimal unpaid, BigDecimal overdue, BigDecimal runningEstimate,
                                List<AdReportQuery.DebtRow> debts, List<PlacementStat> placements) {
    }
}
