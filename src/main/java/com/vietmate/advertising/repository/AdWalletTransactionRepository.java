package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdWalletTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface AdWalletTransactionRepository extends JpaRepository<AdWalletTransaction, Long> {

    /** UC143: the ledger of a wallet, newest first, optionally limited to a period. */
    List<AdWalletTransaction> findByPartnerIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByIdDesc(
            Long partnerId, LocalDateTime from, LocalDateTime to);

    List<AdWalletTransaction> findTop20ByPartnerIdOrderByIdDesc(Long partnerId);
}
