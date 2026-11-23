package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdPrice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AdPriceRepository extends JpaRepository<AdPrice, Long> {

    /** The price in force on a date: the newest row already effective (BR-31). */
    Optional<AdPrice> findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
            AdEnums.Placement placement, LocalDate date);

    boolean existsByPlacementAndEffectiveFrom(AdEnums.Placement placement, LocalDate date);

    List<AdPrice> findAllByOrderByEffectiveFromDescPlacementAsc();
}
