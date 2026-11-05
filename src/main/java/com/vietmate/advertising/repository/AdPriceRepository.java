package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdPrice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AdPriceRepository extends JpaRepository<AdPrice, Long> {

    /** The price valid on a date: the newest row that is already in force. */
    Optional<AdPrice> findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
            AdEnums.Placement placement, LocalDate date);

    boolean existsByPlacementAndEffectiveFrom(AdEnums.Placement placement, LocalDate date);

    List<AdPrice> findAllByOrderByEffectiveFromDescPlacementAsc();
}
