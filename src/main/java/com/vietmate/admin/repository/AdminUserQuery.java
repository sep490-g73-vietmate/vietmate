package com.vietmate.admin.repository;

import com.vietmate.account.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * User data for the admin pages (SCR-39). Native SQL on purpose: rows are read as plain values so that a status
 * the account entity does not know yet (e.g. DEACTIVATED) cannot break the admin list.
 * TODO(Long): replace the updates with account service methods (lock, unlock, markVerified) when they exist.
 */
public interface AdminUserQuery extends Repository<User, Long> {

    interface UserRow {
        Long getId();
        String getEmail();
        String getUsername();
        String getFullName();
        String getAvatarUrl();
        String getRole();
        String getStatus();
        Boolean getVerified();
        Boolean getEmailVerified();
        String getLockReason();
        LocalDateTime getLockedAt();
        LocalDateTime getCreatedAt();
        LocalDateTime getLastLoginAt();
    }

    interface LabelCount {
        String getLabel();
        Long getTotal();
    }

    String COLUMNS = "id, email, username, full_name AS fullName, avatar_url AS avatarUrl, role, status, "
            + "is_verified AS verified, email_verified AS emailVerified, lock_reason AS lockReason, locked_at AS lockedAt, created_at AS createdAt, last_login_at AS lastLoginAt";
    String FILTER = " FROM users WHERE (:kw IS NULL OR email LIKE :kw OR username LIKE :kw OR full_name LIKE :kw)"
            + " AND (:role IS NULL OR role = :role) AND (:status IS NULL OR status = :status)";

    @Query(value = "SELECT " + COLUMNS + FILTER + " ORDER BY created_at DESC, id DESC",
            countQuery = "SELECT COUNT(*)" + FILTER, nativeQuery = true)
    Page<UserRow> search(@Param("kw") String keyword, @Param("role") String role, @Param("status") String status,
                         Pageable pageable);

    @Query(value = "SELECT " + COLUMNS + " FROM users WHERE id = :id", nativeQuery = true)
    Optional<UserRow> findRow(@Param("id") Long id);

    @Query(value = "SELECT " + COLUMNS + " FROM users WHERE id IN (:ids)", nativeQuery = true)
    List<UserRow> findRows(@Param("ids") Collection<Long> ids);

    interface VerificationRow {
        Long getId();
        String getStatus();
        String getRejectReason();
        LocalDateTime getCreatedAt();
        LocalDateTime getReviewedAt();
    }

    /** ID verification requests of a user, newest first (decided in /admin/id-verifications). */
    @Query(value = "SELECT id, status, reject_reason AS rejectReason, created_at AS createdAt, reviewed_at AS reviewedAt "
            + "FROM id_verifications WHERE user_id = :id ORDER BY created_at DESC", nativeQuery = true)
    List<VerificationRow> verificationsOf(@Param("id") Long userId);

    @Query(value = "SELECT status AS label, COUNT(*) AS total FROM users GROUP BY status", nativeQuery = true)
    List<LabelCount> countByStatus();

    @Query(value = "SELECT COUNT(*) FROM users WHERE created_at >= :since", nativeQuery = true)
    long countCreatedSince(@Param("since") LocalDateTime since);

    @Query(value = "SELECT COUNT(*) FROM users WHERE is_verified = TRUE", nativeQuery = true)
    long countVerified();

    @Query(value = "SELECT COUNT(*) FROM trips WHERE owner_id = :id", nativeQuery = true)
    long countOwnedTrips(@Param("id") Long userId);

    @Query(value = "SELECT COUNT(*) FROM trip_members WHERE user_id = :id AND status = 'ACTIVE'", nativeQuery = true)
    long countActiveMemberships(@Param("id") Long userId);

    /** UC121, GBR-06: an Admin account is never locked from this page. Returns the number of changed rows. */
    @Modifying
    @Query(value = "UPDATE users SET status = 'LOCKED', lock_reason = :reason, locked_at = NOW() "
            + "WHERE id = :id AND role <> 'ADMIN' AND status <> 'LOCKED'", nativeQuery = true)
    int lock(@Param("id") Long userId, @Param("reason") String reason);

    /** UC122: the reason is cleared. */
    @Modifying
    @Query(value = "UPDATE users SET status = 'ACTIVE', lock_reason = NULL, locked_at = NULL, failed_login_count = 0, "
            + "lock_until = NULL WHERE id = :id AND status = 'LOCKED'", nativeQuery = true)
    int unlock(@Param("id") Long userId);

    /** GBR-17: a verified account may publish trips. */
    @Modifying
    @Query(value = "UPDATE users SET is_verified = TRUE WHERE id = :id", nativeQuery = true)
    int markVerified(@Param("id") Long userId);
}
