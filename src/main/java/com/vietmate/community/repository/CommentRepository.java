package com.vietmate.community.repository;

import com.vietmate.community.entity.Comment;
import com.vietmate.community.entity.PostStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CommentRepository extends JpaRepository<Comment, Long> {

    /**
     * Retrieves visible comments for a collection of posts ordered chronologically (UC081, DR-19).
     */
    List<Comment> findByPostIdInAndStatusOrderByCreatedAtAscIdAsc(Collection<Long> postIds, PostStatus status);

    /**
     * Retrieves visible comments for a single post ordered chronologically.
     */
    List<Comment> findByPostIdAndStatusOrderByCreatedAtAscIdAsc(Long postId, PostStatus status);

    /**
     * Finds a comment belonging to a specific post.
     */
    Optional<Comment> findByIdAndPostId(Long id, Long postId);

    /**
     * Deletes all comments belonging to a post (UC084).
     */
    void deleteByPostId(Long postId);
}

