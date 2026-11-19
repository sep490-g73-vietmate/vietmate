package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.PaymentForm;
import com.vietmate.advertising.entity.AdEnums;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * SCR-50 Statements & Payments of a partner (W11-4.4, Tỉnh): UC141 View Billing Statements, UC142 Submit Payment,
 * UC143 View Payment History. Statements are made by the cycle job (AdCycleService) and payments are reviewed by the
 * Admin (UC147, UC148 – Bắc).
 */
public interface PartnerBillingService {

    /** UC141: the statements of all the partner's banners, newest cycle first. */
    List<StatementRow> statements(Long userId);

    /**
     * UC142: reports a transfer for an UNPAID or OVERDUE statement of the partner; PENDING until the Admin checks the
     * bank statement. Refused when another payment of the statement is still waiting, or the bank code was used.
     *
     * @param receipt optional, JPG / PNG / WEBP / PDF of at most 5 MB
     */
    Long submitPayment(Long userId, Long statementId, PaymentForm form, MultipartFile receipt);

    /** UC143: the payments the partner reported, newest first, with the Admin's decision and reason. */
    List<PaymentRow> payments(Long userId);

    /** The partner's own receipt file. */
    Resource receipt(Long userId, Long paymentId);

    /**
     * @param payable    UNPAID or OVERDUE and no payment waiting for the Admin: the "Báo đã chuyển khoản" form is shown
     * @param waiting    a payment of this statement is PENDING
     */
    record StatementRow(Long id, Long bannerId, String bannerTitle, AdEnums.Placement placement, int cycleNo,
                        LocalDateTime cycleStart, LocalDateTime cycleEnd, BigDecimal fixedFee, int validClicks,
                        BigDecimal cpcAmount, BigDecimal totalAmount, LocalDateTime dueAt, AdEnums.StatementStatus status,
                        LocalDateTime paidAt, boolean payable, boolean waiting) {
    }

    record PaymentRow(Long id, Long statementId, String bannerTitle, int cycleNo, BigDecimal amount,
                      BigDecimal statementTotal, String bankReference, LocalDateTime transferredAt, LocalDateTime createdAt,
                      AdEnums.PaymentStatus status, String rejectReason, boolean hasReceipt) {
    }
}
