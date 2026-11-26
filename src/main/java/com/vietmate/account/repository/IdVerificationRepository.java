package com.vietmate.account.repository;

import com.vietmate.account.entity.IdVerification;
import com.vietmate.account.entity.VerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface IdVerificationRepository extends JpaRepository<IdVerification, Long> {

    boolean existsByUserIdAndStatus(Long userId, VerificationStatus status);

    Optional<IdVerification> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    /** Oldest first, so the Admin reviews in the order the requests arrived (UC123). */
    List<IdVerification> findByStatusOrderByCreatedAtAsc(VerificationStatus status);

    /** Decided requests whose photos were not deleted yet (JOB-05, GBR-17). */
    @Query("select v from IdVerification v where v.status <> com.vietmate.account.entity.VerificationStatus.PENDING"
            + " and (v.idCardImagePath is not null or v.idCardBackImagePath is not null or v.portraitImagePath is not null)")
    List<IdVerification> findDecidedWithPhotos();
}
