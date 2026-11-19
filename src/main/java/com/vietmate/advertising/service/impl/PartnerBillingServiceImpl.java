package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.PaymentForm;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdPayment;
import com.vietmate.advertising.entity.AdStatement;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdPaymentRepository;
import com.vietmate.advertising.repository.AdStatementRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.PartnerBillingService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** UC141 – UC143 (W11-4.4). */
@Service
public class PartnerBillingServiceImpl implements PartnerBillingService {

    private static final Logger log = LoggerFactory.getLogger(PartnerBillingServiceImpl.class);

    /** Receipts are private: only the partner and the Admin open them. */
    static final String RECEIPT_FOLDER = "private/ad-receipts";

    public static final String NOT_PAYABLE = "Bảng kê này chưa đến kỳ thanh toán hoặc đã được thanh toán.";
    public static final String WAITING = "Bảng kê này đã có khoản chuyển khoản đang chờ Admin xác nhận.";
    public static final String REFERENCE_USED = "Mã giao dịch này đã được báo trước đó.";
    public static final String BEFORE_CYCLE = "Ngày chuyển khoản không được trước ngày bắt đầu kỳ.";
    public static final String FUTURE_DATE = "Ngày chuyển khoản không được ở tương lai.";

    private final PartnerRepository partners;
    private final AdBannerRepository banners;
    private final AdStatementRepository statements;
    private final AdPaymentRepository payments;
    private final FileStorageService files;
    private final Clock clock;

    public PartnerBillingServiceImpl(PartnerRepository partners, AdBannerRepository banners, AdStatementRepository statements,
                                     AdPaymentRepository payments, FileStorageService files, Optional<Clock> clock) {
        this.partners = partners;
        this.banners = banners;
        this.statements = statements;
        this.payments = payments;
        this.files = files;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    @Override
    @Transactional(readOnly = true)
    public List<StatementRow> statements(Long userId) {
        Map<Long, AdBanner> own = bannersOf(partner(userId));
        List<AdStatement> list = own.isEmpty() ? List.of() : statements.findByBannerIdInOrderByCycleStartDescIdDesc(own.keySet());
        Set<Long> waiting = list.isEmpty() ? Set.of() : payments.findByStatementIdInOrderByIdDesc(ids(list)).stream()
                .filter(p -> p.getStatus() == AdEnums.PaymentStatus.PENDING).map(AdPayment::getStatementId)
                .collect(Collectors.toSet());
        List<StatementRow> rows = new ArrayList<>();
        for (AdStatement s : list) {
            AdBanner b = own.get(s.getBannerId());
            boolean wait = waiting.contains(s.getId());
            rows.add(new StatementRow(s.getId(), b.getId(), b.getTitle(), b.getPlacement(), s.getCycleNo(), s.getCycleStart(),
                    s.getCycleEnd(), s.getFixedFee(), s.getValidClicks(), s.getCpcAmount(), s.getTotalAmount(), s.getDueAt(),
                    s.getStatus(), s.getPaidAt(), unpaid(s) && !wait, wait));
        }
        return rows;
    }

    @Override
    @Transactional
    public Long submitPayment(Long userId, Long statementId, PaymentForm form, MultipartFile receipt) {
        Map<Long, AdBanner> own = bannersOf(partner(userId));
        AdStatement s = statements.findById(statementId)
                .filter(x -> own.containsKey(x.getBannerId()))
                .orElseThrow(() -> new NotFoundException("Statement " + statementId));   // another partner's: 404
        if (!unpaid(s)) {
            throw new AdRuleException(NOT_PAYABLE);
        }
        if (payments.existsByStatementIdAndStatus(statementId, AdEnums.PaymentStatus.PENDING)) {
            throw new AdRuleException(WAITING);
        }
        String reference = form.getBankReference().trim();
        if (payments.existsByBankReferenceIgnoreCase(reference)) {
            throw new AdRuleException(REFERENCE_USED);
        }
        LocalDate day = form.getTransferredOn();
        if (day.isAfter(LocalDate.now(clock))) {
            throw new AdRuleException(FUTURE_DATE);
        }
        if (day.isBefore(s.getCycleStart().toLocalDate())) {
            throw new AdRuleException(BEFORE_CYCLE);
        }
        String receiptPath = receipt == null || receipt.isEmpty() ? null
                : files.store(receipt, RECEIPT_FOLDER, FileRules.IMAGE_OR_PDF_5MB).path();
        AdPayment p = new AdPayment();
        p.setStatementId(statementId);
        p.setAmount(form.getAmount());
        p.setBankReference(reference);
        p.setTransferredAt(day.atStartOfDay());
        p.setReceiptImagePath(receiptPath);
        p.setStatus(AdEnums.PaymentStatus.PENDING);
        try {
            Long id = payments.saveAndFlush(p).getId();
            log.info("Partner of user {} reported payment {} for statement {} (UC142)", userId, id, statementId);
            return id;
        } catch (DataIntegrityViolationException e) {
            if (receiptPath != null) {
                files.delete(receiptPath);
            }
            throw new AdRuleException(REFERENCE_USED);   // the same code sent twice at once: uk_ad_payments_bank_reference
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentRow> payments(Long userId) {
        Map<Long, AdBanner> own = bannersOf(partner(userId));
        if (own.isEmpty()) {
            return List.of();
        }
        Map<Long, AdStatement> byId = statements.findByBannerIdInOrderByCycleStartDescIdDesc(own.keySet()).stream()
                .collect(Collectors.toMap(AdStatement::getId, Function.identity()));
        if (byId.isEmpty()) {
            return List.of();
        }
        return payments.findByStatementIdInOrderByIdDesc(byId.keySet()).stream().map(p -> {
            AdStatement s = byId.get(p.getStatementId());
            return new PaymentRow(p.getId(), s.getId(), own.get(s.getBannerId()).getTitle(), s.getCycleNo(), p.getAmount(),
                    s.getTotalAmount(), p.getBankReference(), p.getTransferredAt(), p.getCreatedAt(), p.getStatus(),
                    p.getRejectReason(), p.getReceiptImagePath() != null);
        }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Resource receipt(Long userId, Long paymentId) {
        Map<Long, AdBanner> own = bannersOf(partner(userId));
        AdPayment p = payments.findById(paymentId).orElseThrow(() -> new NotFoundException("Payment " + paymentId));
        boolean mine = statements.findById(p.getStatementId()).map(s -> own.containsKey(s.getBannerId())).orElse(false);
        if (!mine || p.getReceiptImagePath() == null) {
            throw new NotFoundException("Receipt " + paymentId);
        }
        try {
            return files.load(p.getReceiptImagePath());
        } catch (FileStorageException e) {
            throw new NotFoundException("Receipt " + paymentId);
        }
    }

    // ------------------------------------------------------------------ helpers

    private Partner partner(Long userId) {
        return partners.findByUserId(userId).orElseThrow(() -> new AdRuleException(PartnerProfileServiceImpl.NOT_PARTNER));
    }

    private Map<Long, AdBanner> bannersOf(Partner partner) {
        return banners.findByPartnerIdOrderByIdDesc(partner.getId()).stream()
                .collect(Collectors.toMap(AdBanner::getId, Function.identity()));
    }

    /** A closed cycle not paid yet; an OVERDUE one can still be paid so the partner is unblocked (BF-05 step 9). */
    private static boolean unpaid(AdStatement s) {
        return s.getStatus() == AdEnums.StatementStatus.UNPAID || s.getStatus() == AdEnums.StatementStatus.OVERDUE;
    }

    private static List<Long> ids(List<AdStatement> list) {
        return list.stream().map(AdStatement::getId).toList();
    }
}
