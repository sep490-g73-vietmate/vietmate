package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdTopUp;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AdTopUpRepository extends JpaRepository<AdTopUp, Long> {

    /** UC143: the partner's top-ups, newest first. */
    List<AdTopUp> findByPartnerIdOrderByIdDesc(Long partnerId);

    /** UC147 queue: reported transfers, oldest report first. */
    List<AdTopUp> findByStatusAndReportedAtIsNotNullOrderByReportedAtAsc(AdEnums.TopUpStatus status);

    long countByStatusAndReportedAtIsNotNull(AdEnums.TopUpStatus status);

    /** MSG107: one bank transaction code serves one approved top-up (BR-28). */
    boolean existsByApprovedReference(String approvedReference);
}
