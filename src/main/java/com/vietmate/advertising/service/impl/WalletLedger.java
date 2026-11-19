package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.entity.AdEnums.TransactionType;
import com.vietmate.advertising.entity.AdWalletTransaction;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdWalletTransactionRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.common.exception.NotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.function.UnaryOperator;

/**
 * The only place where a wallet balance changes (BR-27): the partner row is locked, the new balance may not be negative and
 * one ledger row is added in the same transaction. Rows are never changed or deleted.
 */
@Component
public class WalletLedger {

    private final PartnerRepository partners;
    private final AdWalletTransactionRepository transactions;

    public WalletLedger(PartnerRepository partners, AdWalletTransactionRepository transactions) {
        this.partners = partners;
        this.transactions = transactions;
    }

    /** Locks the partner row until the end of the caller's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Partner lock(Long partnerId) {
        return partners.findForUpdate(partnerId).orElseThrow(() -> new NotFoundException("Partner " + partnerId));
    }

    /**
     * Adds {@code amount} (negative = debit) to a partner locked with {@link #lock(Long)}.
     *
     * @param refs sets the top-up, click, dispute, note and author of the new row
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AdWalletTransaction post(Partner locked, TransactionType type, BigDecimal amount, LocalDateTime at,
                                    UnaryOperator<AdWalletTransaction> refs) {
        if (amount.signum() == 0) {
            throw new AdRuleException("Số tiền phải khác 0.");
        }
        BigDecimal after = locked.getWalletBalance().add(amount);
        if (after.signum() < 0) {
            throw new AdRuleException("Số dư ví không đủ: ví không bao giờ được âm (BR-27).");
        }
        locked.setWalletBalance(after);
        partners.save(locked);
        return transactions.save(refs.apply(new AdWalletTransaction(locked.getId(), type, amount, after, at)));
    }
}
