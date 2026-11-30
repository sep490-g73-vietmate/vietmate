package com.vietmate.place.repository;

import com.vietmate.place.entity.Place;
import com.vietmate.place.entity.PlaceSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PlaceRepository extends JpaRepository<Place, Long> {

    Optional<Place> findByGooglePlaceId(String googlePlaceId);

    boolean existsByGooglePlaceId(String googlePlaceId);

    /** Other rows of the same sight in a province (an old seed row next to a checked row with opening hours). */
    List<Place> findByProvinceAndNameIgnoreCase(String province, String name);

    /** Candidate list for a destination (GBR-04); uses idx_places_province_type. */
    List<Place> findByProvinceAndPlaceType(String province, String placeType);

    Page<Place> findByProvince(String province, Pageable pageable);

    Page<Place> findBySourceAndProvince(PlaceSource source, String province, Pageable pageable);

    /** Name search inside a province; province and type are optional (null = any). */
    @Query("""
            SELECT p FROM Place p
            WHERE (:province IS NULL OR p.province = :province)
              AND (:placeType IS NULL OR p.placeType = :placeType)
              AND LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%'))""")
    Page<Place> search(@Param("keyword") String keyword, @Param("province") String province,
                       @Param("placeType") String placeType, Pageable pageable);

    @Query("SELECT DISTINCT p.province FROM Place p WHERE p.province IS NOT NULL ORDER BY p.province")
    List<String> findProvinces();

    /** Places per province, most first (home page destinations). Each row = {province, count}. */
    @Query("SELECT p.province, COUNT(p) FROM Place p WHERE p.province IS NOT NULL GROUP BY p.province ORDER BY COUNT(p) DESC")
    List<Object[]> countByProvince();

    /** Provinces of the places whose name or address mentions a text, most places first (advertising: province of a trip page). */
    @Query("SELECT p.province FROM Place p WHERE p.province IS NOT NULL AND (LOWER(p.name) LIKE LOWER(CONCAT('%', :text, '%')) "
            + "OR LOWER(p.address) LIKE LOWER(CONCAT('%', :text, '%'))) GROUP BY p.province ORDER BY COUNT(p) DESC")
    List<String> findProvincesMentioning(@Param("text") String text);
}
