package com.vietmate.admin.repository;

import com.vietmate.admin.entity.ReportStatus;
import com.vietmate.admin.entity.ReportTargetType;
import com.vietmate.admin.entity.ViolationReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ViolationReportRepository extends JpaRepository<ViolationReport, Long> {

    @Query(value = "select r from ViolationReport r join fetch r.category "
            + "where (:status is null or r.status = :status) and (:type is null or r.targetType = :type) "
            + "order by r.createdAt desc, r.id desc",
            countQuery = "select count(r) from ViolationReport r "
                    + "where (:status is null or r.status = :status) and (:type is null or r.targetType = :type)")
    Page<ViolationReport> search(@Param("status") ReportStatus status, @Param("type") ReportTargetType type, Pageable pageable);

    @Query("select r from ViolationReport r join fetch r.category where r.id = :id")
    Optional<ViolationReport> findWithCategory(@Param("id") Long id);

    boolean existsByReporterIdAndTargetTypeAndTargetIdAndStatus(Long reporterId, ReportTargetType type, Long targetId,
                                                                ReportStatus status);

    long countByStatus(ReportStatus status);

    long countByCategory_Id(Long categoryId);

    List<ViolationReport> findByTargetTypeAndTargetIdAndStatus(ReportTargetType type, Long targetId, ReportStatus status);

    @Query("select r.category.id, count(r) from ViolationReport r group by r.category.id")
    List<Object[]> countPerCategory();
}
