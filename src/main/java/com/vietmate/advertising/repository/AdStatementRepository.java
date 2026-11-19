package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdStatement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AdStatementRepository extends JpaRepository<AdStatement, Long> {

    /** UC141: every statement of the partner's banners, newest cycle first. */
    List<AdStatement> findByBannerIdInOrderByCycleStartDescIdDesc(Collection<Long> bannerIds);

    Optional<AdStatement> findFirstByBannerIdAndStatus(Long bannerId, AdEnums.StatementStatus status);

    List<AdStatement> findByStatusAndCycleEndLessThanEqual(AdEnums.StatementStatus status, LocalDateTime time);

    List<AdStatement> findByStatusAndDueAtBefore(AdEnums.StatementStatus status, LocalDateTime time);

    /** Statements of a partner in the given states: a BLOCKED partner stays blocked until none is left. */
    @Query("SELECT COUNT(s) FROM AdStatement s, AdBanner b WHERE s.bannerId = b.id AND b.partnerId = :partnerId AND s.status IN :states")
    long countOfPartner(@Param("partnerId") Long partnerId, @Param("states") Collection<AdEnums.StatementStatus> states);
}
