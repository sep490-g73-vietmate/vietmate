package com.vietmate.community.service;

import com.vietmate.community.dto.AlbumPageViewDto;
import com.vietmate.community.dto.CommentForm;
import com.vietmate.community.dto.CommentViewDto;
import com.vietmate.community.dto.CreatePostForm;
import com.vietmate.community.dto.EditPostForm;
import com.vietmate.community.dto.FeedPageViewDto;
import com.vietmate.community.dto.PhotoViewDto;
import com.vietmate.community.dto.PostViewDto;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * Service contract for Group Posts, Comments, and Group Album in SCR-25 Travel Group Space (UC081–UC090).
 * Owner: Long.
 */
public interface GroupPostService {

    /**
     * Loads the group feed page view including trip metadata, active members, visible posts (newest first),
     * post photos, and visible comments (UC081, DR-18, DR-19).
     */
    FeedPageViewDto getFeedPage(Long tripId, String currentUserEmail);

    /**
     * Creates a new post in the trip group feed (UC082, DR-18).
     */
    PostViewDto createPost(Long tripId, String currentUserEmail, CreatePostForm form, List<MultipartFile> photos);

    /**
     * Edits the text content of an existing post (UC083, GBR-02, DR-19).
     */
    PostViewDto editPost(Long tripId, Long postId, String currentUserEmail, EditPostForm form);

    /**
     * Deletes an existing post along with its comments, photo rows, and physical image files (UC084, GBR-02, DR-19).
     */
    void deletePost(Long tripId, Long postId, String currentUserEmail);

    /**
     * Adds a comment to a visible post in the trip (UC085, DR-18, DR-19).
     */
    CommentViewDto addComment(Long tripId, Long postId, String currentUserEmail, CommentForm form);

    /**
     * Edits an existing comment (UC086, GBR-02, DR-19).
     */
    CommentViewDto editComment(Long tripId, Long postId, Long commentId, String currentUserEmail, CommentForm form);

    /**
     * Deletes an existing comment (UC087, GBR-02, DR-19).
     */
    void deleteComment(Long tripId, Long postId, Long commentId, String currentUserEmail);

    /**
     * Loads a post photo resource after verifying ACTIVE trip membership (UC081, DR-18).
     */
    Resource loadPostPhoto(Long tripId, Long photoId, String currentUserEmail);

    /**
     * Loads the group album page view including trip metadata, active members, and all trip photos
     * ordered newest first with uploader name and upload timestamp (UC088, DR-18).
     */
    AlbumPageViewDto getAlbumPage(Long tripId, String currentUserEmail);

    /**
     * Uploads one or more photos (up to 10, JPG/PNG, <= 5 MB each) to the trip album (UC089, DR-18).
     * If any file in the batch is invalid, no file or database record is saved.
     */
    List<PhotoViewDto> uploadAlbumPhotos(Long tripId, String currentUserEmail, List<MultipartFile> photos);

    /**
     * Deletes a photo from the trip album along with its physical file (UC090, GBR-02, DR-18).
     * Only the uploader or the trip owner may delete. If the photo was attached to a post, the post remains intact.
     */
    void deleteAlbumPhoto(Long tripId, Long photoId, String currentUserEmail);

    /**
     * Loads an album photo resource after verifying ACTIVE trip membership (UC088, DR-18).
     */
    Resource loadAlbumPhoto(Long tripId, Long photoId, String currentUserEmail);
}

