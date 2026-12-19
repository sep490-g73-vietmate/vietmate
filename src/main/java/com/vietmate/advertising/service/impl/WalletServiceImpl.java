package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.dto.TransferForm;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.AdTopUp;
import com.vietmate.advertising.entity.AdWalletTransaction;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.AdTopUpRepository;
import com.vietmate.advertising.repository.AdWalletTransactionRepository;
import com.vietmate.advertising.service.AdClock;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.AdRules;
import com.vietmate.advertising.service.PartnerService;
import com.vietmate.advertising.service.WalletService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;

@Service
public class WalletServiceImpl implements WalletService {

    static final String RECEIPT_FOLDER = "private/ad-topups";

    private final PartnerService partnerService;
    private final AdTopUpRepository topUps;
    private final AdWalletTransactionRepository transactions;
    private final AdPriceRepository prices;
    private final FileStorageService files;
    private final AdClock clock;
    private final AdViews.Bank bank;

    public WalletServiceImpl(PartnerService partnerService, AdTopUpRepository topUps, AdWalletTransactionRepository transactions,
                             AdPriceRepository prices, FileStorageService files, AdClock clock,
                             @Value("${vietmate.ads.bank-name:Vietcombank}") String bankName,
                             @Value("${vietmate.ads.bank-account:0123456789}") String bankAccount,
                             @Value("${vietmate.ads.bank-holder:CONG TY VIETMATE}") String bankHolder) {
        this.partnerService = partnerService;
        this.topUps = topUps;
        this.transactions = transactions;
        this.prices = prices;
        this.files = files;
        this.clock = clock;
        this.bank = new AdViews.Bank(bankName, bankAccount, bankHolder);
    }

    @Override
    @Transactional(readOnly = true)
    public AdViews.Wallet wallet(Long userId) {
        Partner p = partnerService.require(userId);
        BigDecimal cheapest = Arrays.stream(AdEnums.Placement.values())
                .map(pl -> prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(pl, clock.today()))
                .flatMap(java.util.Optional::stream).map(AdPrice::getCpcPrice)
                .min(Comparator.naturalOrder()).orElse(null);
        long clicksLeft = cheapest == null ? 0 : p.getWalletBalance().divide(cheapest, 0, RoundingMode.DOWN).longValue();
        return new AdViews.Wallet(p, cheapest, clicksLeft, topUps.findByPartnerIdOrderByIdDesc(p.getId()),
                transactions.findTop20ByPartnerIdOrderByIdDesc(p.getId()), bank);
    }

    @Override
    @Transactional
    public AdTopUp createTopUp(Long userId, BigDecimal amount) {
        Partner p = partnerService.require(userId);
        if (!p.isActive()) {
            throw new AdRuleException(AdRules.MSG109);
        }
        if (!p.isApproved()) {
            throw new AdRuleException(AdRules.MSG116);
        }
        if (amount == null || amount.compareTo(AdRules.MIN_TOP_UP) < 0) {
            throw new AdRuleException(AdRules.MSG106);
        }
        if (amount.compareTo(new BigDecimal("999999999999")) > 0) {
            throw new AdRuleException("Số tiền nạp tối đa 12 chữ số.");
        }
        if (amount.scale() > 0 && amount.stripTrailingZeros().scale() > 0) {
            throw new AdRuleException("Số tiền nạp phải là số nguyên đồng.");
        }
        AdTopUp t = new AdTopUp();
        t.setPartnerId(p.getId());
        t.setAmount(amount.setScale(0, RoundingMode.UNNECESSARY));
        t.setTransferCode("TMP" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        t.setCreatedAt(clock.now());
        t = topUps.save(t);
        t.setTransferCode(transferCode(t.getId()));
        return t;
    }

    /** Text the transfer must contain so that the Admin finds it on the bank statement (BR-28). */
    static String transferCode(Long id) {
        return String.format("VM NAP %06d", id);
    }

    @Override
    @Transactional
    public void reportTransfer(Long userId, Long topUpId, TransferForm form, MultipartFile receipt) {
        AdTopUp t = own(userId, topUpId);
        if (t.getStatus() != AdEnums.TopUpStatus.PENDING) {
            throw new AdRuleException("Lần nạp này đã được xử lý.");
        }
        String ref = form.getBankReference().trim().toUpperCase();
        if (topUps.existsByApprovedReference(ref)) {
            throw new AdRuleException(AdRules.MSG107);
        }
        if (form.getTransferredAt().isAfter(clock.now().plusMinutes(5))) {
            throw new AdRuleException("Thời điểm chuyển khoản không được ở tương lai.");
        }
        if (form.getTransferredAt().isBefore(t.getCreatedAt().minusDays(1))) {
            throw new AdRuleException("Thời điểm chuyển khoản phải sau lúc tạo yêu cầu nạp tiền.");
        }
        if (receipt != null && !receipt.isEmpty()) {
            String old = t.getReceiptImagePath();
            try {
                t.setReceiptImagePath(files.store(receipt, RECEIPT_FOLDER, FileRules.IMAGE_5MB).path());
            } catch (FileStorageException e) {
                throw new AdRuleException(e.getMessage() + " Ảnh biên lai phải là JPG, PNG hoặc WebP, tối đa 5 MB.");
            }
            if (old != null) {
                files.delete(old);
            }
        }
        t.setBankReference(ref);
        t.setTransferredAt(form.getTransferredAt());
        t.setReportedAt(clock.now());
    }

    @Override
    @Transactional
    public void cancelTopUp(Long userId, Long topUpId) {
        AdTopUp t = own(userId, topUpId);
        if (t.getStatus() != AdEnums.TopUpStatus.PENDING) {
            throw new AdRuleException("Chỉ hủy được lần nạp đang chờ.");
        }
        t.setStatus(AdEnums.TopUpStatus.CANCELLED);
    }

    @Override
    @Transactional(readOnly = true)
    public Resource receipt(Long userId, Long topUpId) {
        AdTopUp t = own(userId, topUpId);
        if (t.getReceiptImagePath() == null) {
            throw new NotFoundException("Receipt");
        }
        try {
            return files.load(t.getReceiptImagePath());
        } catch (FileStorageException e) {
            throw new NotFoundException("Receipt " + topUpId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String transactionsCsv(Long userId, LocalDate from, LocalDate to) {
        Partner p = partnerService.require(userId);
        LocalDate end = to == null ? clock.today() : to;
        LocalDate start = from == null ? end.minusDays(30) : from;
        if (start.isAfter(end)) {
            throw new AdRuleException("Ngày bắt đầu phải trước ngày kết thúc.");
        }
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        StringBuilder sb = new StringBuilder("Thời điểm,Loại,Số tiền,Số dư sau,Ghi chú\r\n");
        for (AdWalletTransaction t : transactions.findByPartnerIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByIdDesc(
                p.getId(), start.atStartOfDay(), end.plusDays(1).atStartOfDay())) {
            sb.append(t.getCreatedAt().format(f)).append(',').append(typeLabel(t.getType())).append(',')
                    .append(t.getAmount().toPlainString()).append(',').append(t.getBalanceAfter().toPlainString()).append(',')
                    .append(csv(t.getNote())).append("\r\n");
        }
        return sb.toString();
    }

    static String typeLabel(AdEnums.TransactionType type) {
        return switch (type) {
            case TOP_UP -> "Nạp tiền";
            case CLICK_CHARGE -> "Trừ click";
            case ADJUSTMENT -> "Điều chỉnh";
        };
    }

    static String csv(String s) {
        if (s == null) {
            return "";
        }
        String v = s.replace("\"", "\"\"");
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v; // keep Excel from running a formula
        }
        return "\"" + v + "\"";
    }

    private AdTopUp own(Long userId, Long topUpId) {
        Partner p = partnerService.require(userId);
        AdTopUp t = topUps.findById(topUpId).orElseThrow(() -> new NotFoundException("Top-up " + topUpId));
        if (!t.getPartnerId().equals(p.getId())) {
            throw new AccessDeniedException("Top-up " + topUpId + " belongs to another partner");
        }
        return t;
    }
}
