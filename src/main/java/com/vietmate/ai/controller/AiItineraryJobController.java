package com.vietmate.ai.controller;

import com.vietmate.ai.service.AiGenerationJobService;
import com.vietmate.ai.service.AiRuleException;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * REST + SSE endpoints for streaming AI itinerary generation (progressive day reveal & background execution).
 */
@RestController
@RequestMapping("/api/ai/itineraries/jobs")
public class AiItineraryJobController {

    private final AiGenerationJobService jobService;
    private final CurrentUserService currentUserService;

    public AiItineraryJobController(
            AiGenerationJobService jobService,
            CurrentUserService currentUserService) {
        this.jobService = jobService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> startJob(
            @ModelAttribute ItineraryForm form,
            org.springframework.validation.BindingResult binding,
            @RequestParam(value = "aiPrompt", required = false) String aiPrompt,
            @RequestParam(value = "specialRequestCodes", required = false) List<String> specialRequestCodes,
            Authentication auth) {
        if (specialRequestCodes != null && (form.getSpecialRequestCodes() == null || form.getSpecialRequestCodes().isEmpty())) {
            form.setSpecialRequestCodes(specialRequestCodes);
        }
        Long userId = currentUserService.requireUserId(auth.getName());
        String problem = com.vietmate.ai.service.AiFormRules.firstProblem(form, binding);
        if (problem != null) {
            return ResponseEntity.badRequest().body(Map.of("error", problem));
        }
        try {
            return ResponseEntity.ok(jobService.startJob(userId, form, aiPrompt));
        } catch (AiRuleException | ItineraryRuleException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Chưa tạo được lịch trình bằng AI lúc này. Vui lòng thử lại sau ít phút."));
        }
    }

    @GetMapping(value = "/{jobId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamJob(@PathVariable String jobId, Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return jobService.subscribe(jobId, userId);
    }

    @GetMapping("/active")
    public ResponseEntity<Map<String, Object>> activeJob(Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        Map<String, Object> active = jobService.findActiveForUser(userId);
        if (active == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(active);
    }

    @GetMapping("/{jobId}")
    public ResponseEntity<Map<String, Object>> jobStatus(@PathVariable String jobId, Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            return ResponseEntity.ok(jobService.status(jobId, userId));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{jobId}/cancel")
    public ResponseEntity<Map<String, Object>> cancelJob(@PathVariable String jobId, Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            return ResponseEntity.ok(jobService.cancelJob(jobId, userId));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }
}
