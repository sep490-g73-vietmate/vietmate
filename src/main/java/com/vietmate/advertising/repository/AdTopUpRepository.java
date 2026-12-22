package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdTopUp;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AdTopUpRepository extends JpaRepository<AdTopUp, Long> {

    /** UC143: the partner's top-ups, newest first. */
    List<AdTopUp> findByPartnerIdOrderByIdDesc(Long partnerId);

    /** UC147 queue: reported transfers, oldest report first. */
    List<AdTopUp> findByStatusAndReportedAtIsNotNullOrderByReportedAtAsc(AdEnums.TopUpStatus status);

    long countByStatusAndReportedAtIsNotNull(AdEnums.TopUpStatus status);

    /** DEF-56: row lock so two Admins cannot approve or reject the same top-up at the same time (BR-28). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from AdTopUp t where t.id = :id")
    Optional<AdTopUp> findForUpdate(@Param("id") Long id);

    /** MSG107: one bank transaction code serves one approved top-up (BR-28). */
    boolean existsByApprovedReference(String approvedReference);
}
