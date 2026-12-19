package com.vietmate.admin.repository;

import com.vietmate.admin.entity.ReportTargetType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Reads and changes the reported things (trips, profiles, posts …) for UC handling reports (FE-08).
 * The SQL is fixed per target type (no user input in table names). The tables belong to other modules
 * and have no entities yet.
 * TODO(Long, Bắc): replace with service calls (hidePost, unpublishTrip …) when the owning modules offer them.
 */
@Repository
public class ModerationTargets {

    /** What the Admin sees about a reported thing, and who is responsible for it. */
    public record Target(ReportTargetType type, Long id, String label, Long responsibleUserId, String state) {
    }

    @PersistenceContext
    private EntityManager em;

    public Optional<Target> find(ReportTargetType type, Long id) {
        String sql = switch (type) {
            case TRIP -> "SELECT title, owner_id, CASE WHEN is_published THEN 'PUBLISHED' ELSE 'PRIVATE' END FROM trips WHERE id = ?1";
            case PROFILE -> "SELECT full_name, id, status FROM users WHERE id = ?1";
            case POST -> "SELECT LEFT(content, 300), author_id, status FROM posts WHERE id = ?1";
            case COMMENT -> "SELECT LEFT(content, 300), author_id, status FROM comments WHERE id = ?1";
            case MESSAGE -> "SELECT LEFT(COALESCE(content, '[Ảnh]'), 300), sender_id, status FROM messages WHERE id = ?1";
        };
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(sql).setParameter(1, id).getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] r = rows.get(0);
        return Optional.of(new Target(type, id, (String) r[0], ((Number) r[1]).longValue(), (String) r[2]));
    }

    /**
     * UC025: a user may only report what they can see – a profile; a trip that is public, a visible recommended
     * trip or one they are an ACTIVE member of; a post, comment or message of a trip they are an ACTIVE member of
     * (BR-07). Without this check the report form showed the start of a private group post to anyone.
     */
    public boolean visibleTo(ReportTargetType type, Long id, Long userId) {
        String member = "EXISTS (SELECT 1 FROM trip_members m WHERE m.trip_id = %s AND m.user_id = ?2 AND m.status = 'ACTIVE')";
        String sql = switch (type) {
            case PROFILE -> "SELECT COUNT(*) FROM users WHERE id = ?1 AND ?2 IS NOT NULL";
            case TRIP -> "SELECT COUNT(*) FROM trips t WHERE t.id = ?1 AND (t.is_published"
                    + " OR EXISTS (SELECT 1 FROM recommended_trips rt WHERE rt.trip_id = t.id AND rt.status = 'VISIBLE')"
                    + " OR " + member.formatted("t.id") + ")";
            case POST -> "SELECT COUNT(*) FROM posts p WHERE p.id = ?1 AND " + member.formatted("p.trip_id");
            case COMMENT -> "SELECT COUNT(*) FROM comments c JOIN posts p ON p.id = c.post_id WHERE c.id = ?1 AND "
                    + member.formatted("p.trip_id");
            case MESSAGE -> "SELECT COUNT(*) FROM messages x WHERE x.id = ?1 AND " + member.formatted("x.trip_id");
        };
        Number n = (Number) em.createNativeQuery(sql).setParameter(1, id).setParameter(2, userId).getSingleResult();
        return n.longValue() > 0;
    }

    /**
     * HIDE_CONTENT (UC128): posts, comments and messages get status HIDDEN; for a TRIP it is the recommended
     * trip shared from it that is hidden (a recommended trip is reported as TRIP). Returns the rows changed.
     */
    public int hide(ReportTargetType type, Long id) {
        String sql = switch (type) {
            case POST -> "UPDATE posts SET status = 'HIDDEN' WHERE id = ?1";
            case COMMENT -> "UPDATE comments SET status = 'HIDDEN' WHERE id = ?1";
            case MESSAGE -> "UPDATE messages SET status = 'HIDDEN' WHERE id = ?1";
            case TRIP -> "UPDATE recommended_trips SET status = 'HIDDEN' WHERE trip_id = ?1";
            default -> throw new IllegalArgumentException("Cannot hide " + type);
        };
        return em.createNativeQuery(sql).setParameter(1, id).executeUpdate();
    }

    /** UNPUBLISH_TRIP: the trip disappears from the public list. */
    public int unpublishTrip(Long tripId) {
        return em.createNativeQuery("UPDATE trips SET is_published = FALSE WHERE id = ?1")
                .setParameter(1, tripId).executeUpdate();
    }
}
