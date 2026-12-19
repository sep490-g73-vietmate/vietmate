package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.Partner;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface PartnerRepository extends JpaRepository<Partner, Long> {

    /** At most one partner profile per user (uk_partners_user, BR-26). */
    Optional<Partner> findByUserId(Long userId);

    /** Row lock for every change of the wallet: top-up, click charge, adjustment (BR-27, BR-31). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Partner p where p.id = :id")
    Optional<Partner> findForUpdate(@Param("id") Long id);

    List<Partner> findAllByOrderByCreatedAtDesc();

    List<Partner> findByStatus(AdEnums.PartnerStatus status);

    /** MSG115: one partner profile per tax code (uk_partners_tax_code). */
    Optional<Partner> findByTaxCode(String taxCode);

    /** UC155: profiles waiting for the Admin's check of the documents. */
    List<Partner> findByVerificationStatusOrderByIdAsc(AdEnums.PartnerVerification status);

    long countByVerificationStatus(AdEnums.PartnerVerification status);

    @Query("select coalesce(sum(p.walletBalance), 0) from Partner p")
    BigDecimal sumBalances();
}
