package com.vietmate.ai.service;

import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

/**
 * Manages asynchronous AI itinerary generation jobs with real-time SSE streaming (progressive day rendering)
 * and background completion notifications (UC018 / NotificationType.SYSTEM).
 */
@Service
public class AiGenerationJobService {

    private static final Logger log = LoggerFactory.getLogger(AiGenerationJobService.class);
    private static final long JOB_TTL_MS = Duration.ofMinutes(30).toMillis();
    private static final long SSE_TIMEOUT_MS = 210_000L;

    public enum Status {
        RUNNING, DONE, FAILED, CANCELLED
    }

    private final AiItineraryService aiItineraryService;
    private final Executor aiTaskExecutor;
    private AiCoinService aiCoinService;
    private NotificationService notificationService;

    private final Map<String, JobRecord> jobs = new ConcurrentHashMap<>();

    public AiGenerationJobService(
            AiItineraryService aiItineraryService,
            @Qualifier("aiTaskExecutor") Executor aiTaskExecutor) {
        this.aiItineraryService = aiItineraryService;
        this.aiTaskExecutor = aiTaskExecutor;
    }

    @Autowired(required = false)
    public void setAiCoinService(AiCoinService aiCoinService) {
        this.aiCoinService = aiCoinService;
    }

    @Autowired(required = false)
    public void setNotificationService(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /**
     * Validates form inputs & AI coin balance synchronously, then launches itinerary generation in the background.
     */
    public Map<String, Object> startJob(Long userId, ItineraryForm form, String extraPrompt) {
        pruneExpiredJobs();

        if (form == null || form.getDestination() == null || form.getDestination().isBlank()) {
            throw new AiRuleException("Vui lòng nhập điểm đến.");
        }
        int days = form.days();
        if (days < 1 || days > AiCoinPricing.MAX_AI_DAYS) {
            throw new AiRuleException("Tạo bằng AI hỗ trợ chuyến từ 1 đến " + AiCoinPricing.MAX_AI_DAYS + " ngày.");
        }
        AiInputSafetyGuard.validateItineraryInputs(form, extraPrompt);
        SpecialRequestCatalog.validateAndNormalize(form.getSpecialRequestCodes());
        if (aiCoinService != null) {
            aiCoinService.requireBalance(userId, AiCoinPricing.costForGenerate(days));
        }

        String destination = form.getDestination().trim();
        int nights = form.nights();
        int partySize = form.getPartySize() != null && form.getPartySize() > 0 ? form.getPartySize() : 1;
        long budgetPerPerson = form.getBudgetPerPerson() != null ? form.getBudgetPerPerson().longValue() : 0L;
        long budgetTotal = form.getBudget() != null ? form.getBudget().longValue() : budgetPerPerson * partySize;
        String styleLabel = styleLabelOf(form.getTravelStyle());

        String jobId = UUID.randomUUID().toString();
        JobRecord record = new JobRecord(jobId, userId, destination, days, nights, partySize,
                budgetPerPerson, budgetTotal, styleLabel);
        jobs.put(jobId, record);

        record.taskFuture = java.util.concurrent.CompletableFuture.runAsync(
                () -> runJob(record, form, extraPrompt), aiTaskExecutor);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("jobId", jobId);
        res.put("destination", destination);
        res.put("days", days);
        res.put("nights", nights);
        return res;
    }

    public Map<String, Object> cancelJob(String jobId, Long userId) {
        JobRecord record = requireOwnedJob(jobId, userId);
        if (record.status == Status.RUNNING) {
            record.cancelled = true;
            record.status = Status.CANCELLED;
            record.stageMessage = "Đã hủy tạo lịch trình.";
            if (record.taskFuture != null) {
                record.taskFuture.cancel(true);
            }
            record.emit("cancelled", Map.of("message", "Bạn đã hủy tạo lịch trình (0 xu bị trừ)."));
            record.completeAll();
        }
        return statusMapOf(record);
    }

    public Map<String, Object> findActiveForUser(Long userId) {
        pruneExpiredJobs();
        JobRecord latest = null;
        for (JobRecord r : jobs.values()) {
            if (!r.userId.equals(userId)) {
                continue;
            }
            if (r.status == Status.RUNNING) {
                if (latest == null || r.createdAtMs > latest.createdAtMs) {
                    latest = r;
                }
            }
        }
        return latest != null ? statusMapOf(latest) : null;
    }

    private static String styleLabelOf(com.vietmate.itinerary.entity.TripTravelStyle style) {
        if (style == null) {
            return "Tự do";
        }
        return switch (style) {
            case RELAXED -> "Thong thả";
            case BALANCED -> "Cân bằng";
            case ADVENTUROUS -> "Khám phá";
        };
    }

    private void runJob(JobRecord record, ItineraryForm form, String extraPrompt) {
        AiGenerationProgressListener listener = new AiGenerationProgressListener() {
            @Override
            public void onStage(int step, int totalSteps, String message) {
                if (record.cancelled || Thread.currentThread().isInterrupted()) {
                    throw new java.util.concurrent.CancellationException("Job cancelled by user");
                }
                record.step = step;
                record.totalSteps = totalSteps;
                record.stageMessage = message;
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("step", step);
                payload.put("totalSteps", totalSteps);
                payload.put("message", message);
                record.emit("stage", payload);
            }

            @Override
            public boolean isCancelled() {
                return record.cancelled;
            }

            @Override
            public void onFallbackPlanner() {
                record.fallback = true;
            }

            @Override
            public void onDayReady(int dayNumber, String theme, List<Map<String, Object>> activities) {
                if (record.cancelled || Thread.currentThread().isInterrupted()) {
                    throw new java.util.concurrent.CancellationException("Job cancelled by user");
                }
                record.readyDaysCount++;
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("day", dayNumber);
                payload.put("theme", theme != null ? theme : "");
                payload.put("activities", activities != null ? activities : List.of());
                record.emit("day_ready", payload);
            }
        };

        try {
            Long tripId = aiItineraryService.generateItinerary(record.userId, form, extraPrompt, listener);
            if (record.cancelled || Thread.currentThread().isInterrupted()) {
                record.status = Status.CANCELLED;
                record.completeAll();
                return;
            }
            record.tripId = tripId;
            record.redirectUrl = "/itineraries/" + tripId + (record.fallback ? "?fallback=1" : "");
            record.status = Status.DONE;

            Map<String, Object> donePayload = new LinkedHashMap<>();
            donePayload.put("tripId", tripId);
            donePayload.put("redirectUrl", record.redirectUrl);
            donePayload.put("fallback", record.fallback);
            record.emit("done", donePayload);
            record.completeAll();

            if (notificationService != null) {
                try {
                    notificationService.notify(
                            record.userId,
                            NotificationType.SYSTEM,
                            record.fallback ? "Lịch trình đã sẵn sàng (bộ lập lịch dự phòng)" : "Lịch trình AI đã sẵn sàng!",
                            record.fallback
                                    ? "AI chưa phản hồi nên lịch trình " + record.days + " ngày tại " + record.destination
                                            + " được lập bằng bộ lập lịch dự phòng. Không trừ Xu AI. Bấm để xem và tùy chỉnh."
                                    : "Lịch trình " + record.days + " ngày tại " + record.destination + " đã tạo xong. Bấm để xem và tùy chỉnh.",
                            record.redirectUrl);
                } catch (Exception notifEx) {
                    log.warn("Failed to send UC018 completion notification for job {}: {}", record.jobId, notifEx.getMessage());
                }
            }
        } catch (AiRuleException | ItineraryRuleException e) {
            if (!record.cancelled) {
                failJob(record, e.getMessage());
            }
        } catch (Exception e) {
            if (!record.cancelled) {
                log.warn("Async AI itinerary job {} failed", record.jobId, e);
                failJob(record, "Chưa tạo được lịch trình bằng AI lúc này. Vui lòng thử lại sau ít phút, Xu AI của bạn chưa bị trừ.");
            }
        }
    }

    private void failJob(JobRecord record, String message) {
        record.status = Status.FAILED;
        record.errorMessage = message;
        Map<String, Object> errPayload = new LinkedHashMap<>();
        errPayload.put("message", message);
        record.emit("error_msg", errPayload);
        record.completeAll();
    }

    public SseEmitter subscribe(String jobId, Long userId) {
        JobRecord record = requireOwnedJob(jobId, userId);
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        emitter.onCompletion(() -> record.emitters.remove(emitter));
        emitter.onTimeout(() -> record.emitters.remove(emitter));
        emitter.onError(ex -> record.emitters.remove(emitter));

        synchronized (record.history) {
            for (SseEvent ev : record.history) {
                try {
                    emitter.send(SseEmitter.event().name(ev.name).data(ev.data));
                } catch (IOException e) {
                    return emitter;
                }
            }
            if (record.status == Status.RUNNING) {
                record.emitters.add(emitter);
            } else {
                emitter.complete();
            }
        }
        return emitter;
    }

    public Map<String, Object> status(String jobId, Long userId) {
        return statusMapOf(requireOwnedJob(jobId, userId));
    }

    private Map<String, Object> statusMapOf(JobRecord record) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobId", record.jobId);
        out.put("status", record.status.name());
        out.put("destination", record.destination);
        out.put("days", record.days);
        out.put("nights", record.nights);
        out.put("partySize", record.partySize);
        out.put("budgetPerPerson", record.budgetPerPerson);
        out.put("budgetTotal", record.budgetTotal);
        out.put("travelStyleLabel", record.travelStyleLabel);
        out.put("step", record.step);
        out.put("totalSteps", record.totalSteps);
        out.put("stageMessage", record.stageMessage);
        out.put("readyDaysCount", record.readyDaysCount);
        out.put("tripId", record.tripId);
        out.put("redirectUrl", record.redirectUrl);
        out.put("errorMessage", record.errorMessage);
        out.put("waitingUrl", "/itineraries/ai-generating/" + record.jobId);
        return out;
    }

    private JobRecord requireOwnedJob(String jobId, Long userId) {
        JobRecord record = jobs.get(jobId);
        if (record == null || !record.userId.equals(userId)) {
            throw new NoSuchElementException("Không tìm thấy tác vụ tạo lịch trình.");
        }
        return record;
    }

    private void pruneExpiredJobs() {
        long cutoff = System.currentTimeMillis() - JOB_TTL_MS;
        jobs.entrySet().removeIf(e -> e.getValue().createdAtMs < cutoff && e.getValue().status != Status.RUNNING);
    }

    private record SseEvent(String name, Map<String, Object> data) {
    }

    private static final class JobRecord {
        final String jobId;
        final Long userId;
        final String destination;
        final int days;
        final int nights;
        final int partySize;
        final long budgetPerPerson;
        final long budgetTotal;
        final String travelStyleLabel;
        final long createdAtMs = System.currentTimeMillis();
        final List<SseEvent> history = new ArrayList<>();
        final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

        volatile java.util.concurrent.Future<?> taskFuture;
        volatile boolean cancelled = false;
        volatile Status status = Status.RUNNING;
        volatile int step = 1;
        volatile int totalSteps = 4;
        volatile String stageMessage = "Đang tìm điểm tham quan phù hợp...";
        volatile int readyDaysCount = 0;
        volatile Long tripId;
        volatile String redirectUrl;
        volatile boolean fallback;
        volatile String errorMessage;

        JobRecord(String jobId, Long userId, String destination, int days, int nights, int partySize,
                  long budgetPerPerson, long budgetTotal, String travelStyleLabel) {
            this.jobId = jobId;
            this.userId = userId;
            this.destination = destination;
            this.days = days;
            this.nights = nights;
            this.partySize = partySize;
            this.budgetPerPerson = budgetPerPerson;
            this.budgetTotal = budgetTotal;
            this.travelStyleLabel = travelStyleLabel;
        }

        void emit(String eventName, Map<String, Object> payload) {
            SseEvent ev = new SseEvent(eventName, payload);
            synchronized (history) {
                history.add(ev);
            }
            for (SseEmitter emitter : emitters) {
                try {
                    emitter.send(SseEmitter.event().name(eventName).data(payload));
                } catch (Exception ex) {
                    emitters.remove(emitter);
                }
            }
        }

        void completeAll() {
            for (SseEmitter emitter : emitters) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                }
            }
            emitters.clear();
        }
    }
}
