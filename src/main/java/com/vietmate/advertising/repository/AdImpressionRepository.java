package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdImpression;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface AdImpressionRepository extends JpaRepository<AdImpression, Long> {

    /** JOB-05: detailed impressions are kept 90 days; the daily statistics stay. */
    @Modifying
    @Query("delete from AdImpression i where i.createdAt < :before")
    int deleteOlderThan(@Param("before") LocalDateTime before);
}
