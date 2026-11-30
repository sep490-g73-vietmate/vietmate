package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.dto.TransferForm;
import com.vietmate.advertising.entity.AdTopUp;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Partner side of the prepaid wallet: UC141 Top Up Wallet, UC142 Report Bank Transfer, UC143 View Wallet Transactions (BR-27, BR-28). */
public interface WalletService {

    AdViews.Wallet wallet(Long userId);

    /** UC141: a top-up request with its transfer code "VM NAP nnnnnn"; MSG106 below 200,000 VND, MSG109 for a locked partner. */
    AdTopUp createTopUp(Long userId, BigDecimal amount);

    /** UC142: the bank transaction code, time and an optional receipt; MSG107 when the code was already approved. */
    void reportTransfer(Long userId, Long topUpId, TransferForm form, MultipartFile receipt);

    /** A top-up still waiting can be cancelled by the partner. */
    void cancelTopUp(Long userId, Long topUpId);

    Resource receipt(Long userId, Long topUpId);

    /** UC143: the ledger of a period as CSV for Excel. */
    String transactionsCsv(Long userId, LocalDate from, LocalDate to);
}
