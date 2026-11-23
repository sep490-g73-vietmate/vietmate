package com.vietmate.community.controller;

import com.vietmate.common.exception.BusinessException;
import com.vietmate.community.dto.AlbumPageViewDto;
import com.vietmate.community.dto.ChatMessageDto;
import com.vietmate.community.dto.CommentForm;
import com.vietmate.community.dto.CreatePostForm;
import com.vietmate.community.dto.EditPostForm;
import com.vietmate.community.dto.FeedPageViewDto;
import com.vietmate.community.service.GroupPostService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Controller for SCR-25 Travel Group Space – Group Posts & Comments (UC081–UC087).
 * Owner: Long.
 */
@Controller
public class CommunityController {

    private final GroupPostService groupPostService;
    private final MessageSource messageSource;

    public CommunityController(GroupPostService groupPostService) {
        this(groupPostService, null);
    }

    @Autowired
    public CommunityController(GroupPostService groupPostService, MessageSource messageSource) {
        this.groupPostService = groupPostService;
        this.messageSource = messageSource != null ? messageSource : buildDefaultMessageSource();
    }

    private static MessageSource buildDefaultMessageSource() {
        ResourceBundleMessageSource ms = new ResourceBundleMessageSource();
        ms.setBasename("messages/community");
        ms.setDefaultEncoding(StandardCharsets.UTF_8.name());
        ms.setUseCodeAsDefaultMessage(true);
        return ms;
    }

    private String msg(String key, Object... args) {
        return messageSource.getMessage(key, args, LocaleContextHolder.getLocale());
    }

    /**
     * SCR-25 Travel Group Space – Tab Bài viết (UC081).
     */
    @GetMapping({"/trips/{tripId}/posts", "/trips/{tripId}/group"})
    public String viewGroupPosts(
            @PathVariable Long tripId,
            Model model,
            Principal principal) {
        String email = principal != null ? principal.getName() : null;
        FeedPageViewDto feed = groupPostService.getFeedPage(tripId, email);
        if (feed == null) {
            feed = new FeedPageViewDto();
            feed.setTripId(tripId);
            feed.setCurrentUserEmail(email);
            feed.setCurrentUserName(email != null ? email : "");
            feed.setCurrentUserInitials(ChatMessageDto.computeInitials(email));
        }
        model.addAttribute("feed", feed);
        model.addAttribute("posts", feed.getPosts());
        model.addAttribute("tripId", tripId);
        model.addAttribute("msg09Post", msg("community.MSG09.post"));
        model.addAttribute("msg09Comment", msg("community.MSG09.comment"));
        return "community/feed";
    }

    /**
     * Creates a new group post with text and/or up to 10 photos (UC082).
     */
    @PostMapping("/trips/{tripId}/posts")
    public String createPost(
            @PathVariable Long tripId,
            @ModelAttribute CreatePostForm form,
            @RequestParam(value = "photos", required = false) List<MultipartFile> photos,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        try {
            groupPostService.createPost(tripId, email, form, photos);
            redirectAttributes.addFlashAttribute("feedSuccess", msg("community.MSG05"));
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("feedError", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/posts";
    }

    /**
     * Edits the text content of an existing post (UC083).
     */
    @PostMapping("/trips/{tripId}/posts/{postId}/edit")
    public String editPost(
            @PathVariable Long tripId,
            @PathVariable Long postId,
            @ModelAttribute EditPostForm form,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        try {
            groupPostService.editPost(tripId, postId, email, form);
            redirectAttributes.addFlashAttribute("feedSuccess", msg("community.MSG05"));
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("feedError", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/posts";
    }

    /**
     * Deletes an existing post along with its comments and attached photos (UC084).
     */
    @PostMapping("/trips/{tripId}/posts/{postId}/delete")
    public String deletePost(
            @PathVariable Long tripId,
            @PathVariable Long postId,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        groupPostService.deletePost(tripId, postId, email);
        redirectAttributes.addFlashAttribute("feedSuccess", msg("community.MSG06"));
        return "redirect:/trips/" + tripId + "/posts";
    }

    /**
     * Adds a comment to a post (UC085).
     */
    @PostMapping("/trips/{tripId}/posts/{postId}/comments")
    public String addComment(
            @PathVariable Long tripId,
            @PathVariable Long postId,
            @ModelAttribute CommentForm form,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        try {
            groupPostService.addComment(tripId, postId, email, form);
            redirectAttributes.addFlashAttribute("feedSuccess", msg("community.MSG05"));
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("feedError", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/posts";
    }

    /**
     * Edits a comment (UC086). Supports both /trips/{tripId}/comments/{commentId}/edit
     * and /trips/{tripId}/posts/{postId}/comments/{commentId}/edit.
     */
    @PostMapping({
            "/trips/{tripId}/comments/{commentId}/edit",
            "/trips/{tripId}/posts/{postId}/comments/{commentId}/edit"
    })
    public String editComment(
            @PathVariable Long tripId,
            @PathVariable(required = false) Long postId,
            @PathVariable Long commentId,
            @ModelAttribute CommentForm form,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        try {
            groupPostService.editComment(tripId, postId, commentId, email, form);
            redirectAttributes.addFlashAttribute("feedSuccess", msg("community.MSG05"));
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("feedError", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/posts";
    }

    /**
     * Deletes a comment (UC087). Supports both /trips/{tripId}/comments/{commentId}/delete
     * and /trips/{tripId}/posts/{postId}/comments/{commentId}/delete.
     */
    @PostMapping({
            "/trips/{tripId}/comments/{commentId}/delete",
            "/trips/{tripId}/posts/{postId}/comments/{commentId}/delete"
    })
    public String deleteComment(
            @PathVariable Long tripId,
            @PathVariable(required = false) Long postId,
            @PathVariable Long commentId,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        groupPostService.deleteComment(tripId, postId, commentId, email);
        redirectAttributes.addFlashAttribute("feedSuccess", msg("community.MSG06"));
        return "redirect:/trips/" + tripId + "/posts";
    }

    /**
     * Streams a post photo securely for ACTIVE trip members only (UC081, DR-18).
     */
    @GetMapping("/trips/{tripId}/posts/photos/{photoId}")
    @ResponseBody
    public ResponseEntity<Resource> servePostPhoto(
            @PathVariable Long tripId,
            @PathVariable Long photoId,
            Principal principal) {
        String email = principal != null ? principal.getName() : null;
        Resource resource = groupPostService.loadPostPhoto(tripId, photoId, email);
        MediaType mediaType = detectMediaType(resource);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                .body(resource);
    }

    /**
     * SCR-25 Travel Group Space – Tab Album (UC088, UC157).
     */
    @GetMapping({"/trips/{tripId}/album", "/trips/{tripId}/group/album"})
    public String viewGroupAlbum(
            @PathVariable Long tripId,
            @RequestParam(value = "folderId", required = false) Long folderId,
            Model model,
            Principal principal) {
        String email = principal != null ? principal.getName() : null;
        AlbumPageViewDto album = groupPostService.getAlbumPage(tripId, folderId, email);
        if (album == null) {
            album = new AlbumPageViewDto();
            album.setTripId(tripId);
            album.setCurrentUserEmail(email);
            album.setCurrentUserName(email != null ? email : "");
            album.setCurrentUserInitials(ChatMessageDto.computeInitials(email));
        }
        model.addAttribute("album", album);
        model.addAttribute("photos", album.getPhotos());
        model.addAttribute("folders", album.getFolders());
        model.addAttribute("selectedFolderId", album.getSelectedFolderId());
        model.addAttribute("tripId", tripId);
        model.addAttribute("msg09Photo", msg("community.MSG09.photo"));
        return "community/album";
    }

    /**
     * Creates a new album folder in a trip (UC157).
     */
    @PostMapping("/trips/{tripId}/album/folders")
    public String createAlbumFolder(
            @PathVariable Long tripId,
            @RequestParam("name") String name,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        try {
            var folder = groupPostService.createFolder(tripId, email, name);
            redirectAttributes.addFlashAttribute("albumSuccess", msg("album.folder.create.success"));
            return "redirect:/trips/" + tripId + "/album?folderId=" + folder.getId();
        } catch (BusinessException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("albumError", ex.getMessage());
            return "redirect:/trips/" + tripId + "/album";
        }
    }

    /**
     * Renames an album folder in a trip (UC157).
     */
    @PostMapping("/trips/{tripId}/album/folders/{folderId}/rename")
    public String renameAlbumFolder(
            @PathVariable Long tripId,
            @PathVariable Long folderId,
            @RequestParam("name") String name,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        try {
            groupPostService.renameFolder(tripId, folderId, email, name);
            redirectAttributes.addFlashAttribute("albumSuccess", msg("album.folder.rename.success"));
        } catch (BusinessException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("albumError", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/album?folderId=" + folderId;
    }

    /**
     * Deletes an album folder and safely moves photos to default 'Chung' (UC157).
     */
    @PostMapping("/trips/{tripId}/album/folders/{folderId}/delete")
    public String deleteAlbumFolder(
            @PathVariable Long tripId,
            @PathVariable Long folderId,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        try {
            groupPostService.deleteFolder(tripId, folderId, email);
            redirectAttributes.addFlashAttribute("albumSuccess", msg("album.folder.delete.success"));
        } catch (BusinessException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("albumError", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/album";
    }

    /**
     * Uploads one or more photos (up to 10, JPG/PNG, <= 5 MB each) to the trip album (UC089, UC157).
     */
    @PostMapping("/trips/{tripId}/album/photos")
    public String uploadAlbumPhotos(
            @PathVariable Long tripId,
            @RequestParam(value = "folderId", required = false) Long folderId,
            @RequestParam(value = "photos", required = false) List<MultipartFile> photos,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        try {
            groupPostService.uploadAlbumPhotos(tripId, folderId, email, photos);
            redirectAttributes.addFlashAttribute("albumSuccess", msg("community.MSG05"));
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("albumError", ex.getMessage());
        }
        String redirectUrl = "/trips/" + tripId + "/album";
        if (folderId != null) {
            redirectUrl += "?folderId=" + folderId;
        }
        return "redirect:" + redirectUrl;
    }

    /**
     * Deletes a photo from the trip album (UC090).
     */
    @PostMapping("/trips/{tripId}/album/photos/{photoId}/delete")
    public String deleteAlbumPhoto(
            @PathVariable Long tripId,
            @PathVariable Long photoId,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        String email = principal != null ? principal.getName() : null;
        groupPostService.deleteAlbumPhoto(tripId, photoId, email);
        redirectAttributes.addFlashAttribute("albumSuccess", msg("community.MSG06"));
        return "redirect:/trips/" + tripId + "/album";
    }

    /**
     * Streams an album photo securely for ACTIVE trip members only (UC088, DR-18).
     */
    @GetMapping("/trips/{tripId}/album/photos/{photoId}/file")
    @ResponseBody
    public ResponseEntity<Resource> serveAlbumPhoto(
            @PathVariable Long tripId,
            @PathVariable Long photoId,
            Principal principal) {
        String email = principal != null ? principal.getName() : null;
        Resource resource = groupPostService.loadAlbumPhoto(tripId, photoId, email);
        MediaType mediaType = detectMediaType(resource);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                .body(resource);
    }

    /** SCR-26 Group Chat – UC068. Redirects to main chat controller. */
    @GetMapping("/trips/{tripId}/group/chat")
    public String chat(@PathVariable Long tripId) {
        return "redirect:/trips/" + tripId + "/chat";
    }

    private MediaType detectMediaType(Resource resource) {
        if (resource == null) {
            return MediaType.IMAGE_JPEG;
        }
        String filename = resource.getFilename();
        if (filename != null && filename.toLowerCase().endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        try (InputStream is = resource.getInputStream()) {
            byte[] header = new byte[4];
            if (is.read(header) == 4
                    && (header[0] & 0xFF) == 0x89
                    && (header[1] & 0xFF) == 0x50
                    && (header[2] & 0xFF) == 0x4E
                    && (header[3] & 0xFF) == 0x47) {
                return MediaType.IMAGE_PNG;
            }
        } catch (IOException ignored) {
            // Default to JPEG
        }
        return MediaType.IMAGE_JPEG;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ModelAndView handleAccessDenied(AccessDeniedException ex, HttpServletResponse response) {
        String msg07 = StringUtils.hasText(ex.getMessage()) ? ex.getMessage() : msg("community.MSG07");
        response.setStatus(HttpStatus.FORBIDDEN.value());
        ModelAndView mav = new ModelAndView("error");
        mav.setStatus(HttpStatus.FORBIDDEN);
        mav.addObject("status", HttpStatus.FORBIDDEN.value());
        mav.addObject("message", msg07);
        mav.addObject("feedError", msg07);
        mav.addObject("albumError", msg07);
        return mav;
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException ex,
            RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("feedError", msg("community.MSG04"));
        redirectAttributes.addFlashAttribute("albumError", msg("community.MSG04"));
        return "redirect:/";
    }
}
