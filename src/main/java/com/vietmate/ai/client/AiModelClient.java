package com.vietmate.ai.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.service.AiGenerationProgressListener;
import com.vietmate.ai.service.AiPromptBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * External AI Model Client (API-01) for itinerary generation, partial
 * regeneration and fix suggestions
 * (UC041, UC042, UC043, UC044).
 * <p>
 * Supports calling the fine-tuned model via:
 * </p>
 * <ul>
 * <li>Python AI HTTP service ({@code ai/service.py}) when
 * {@code vietmate.ai.service-url} is set</li>
 * <li>Fine-tuned QLoRA / GGUF model served by Ollama when
 * {@code vietmate.ai.ollama-url} is set</li>
 * <li>Gemini Generative Language API ({@code generateContent} with JSON mode
 * and {@code SYSTEM_PROMPT})</li>
 * </ul>
 * <p>
 * Enforces a 60-second timeout per call, retries once on transient
 * failure/timeout (SRS UC041 Step 3,
 * UC042 Step 5, UC043 Step 4), and performs one automatic self-repair round
 * when schema/constraint validation
 * detects issues.
 * </p>
 */
@Component
public class AiModelClient {

    private static final Logger log = LoggerFactory.getLogger(AiModelClient.class);

    public static final String GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";
    public static final String OPENROUTER_CHAT_URL = "https://openrouter.ai/api/v1/chat/completions";
    public static final String DEFAULT_OPENROUTER_MODEL = "google/gemini-2.5-flash";
    public static final String FALLBACK_OPENROUTER_MODEL = "google/gemini-2.5-flash-lite";
    public static final int DEFAULT_TIMEOUT_SECONDS = 180;
    /**
     * Share of AI_TIMEOUT_SECONDS given to the fine-tuned model on Colab when a
     * cloud fallback exists; the rest goes to OpenRouter / Gemini.
     */
    public static final int OLLAMA_SHARE_SECONDS = 130;
    /**
     * Moment by which the whole request (all models, retries and the self-repair
     * round) must end (API-01).
     */
    private static final ThreadLocal<Long> DEADLINE = new ThreadLocal<>();
    /** Optional per-request streaming progress listener for progressive day rendering over SSE. */
    private static final ThreadLocal<AiGenerationProgressListener> PROGRESS_LISTENER = new ThreadLocal<>();
    /** Day offset for multi-leg trips so streamed day numbers match the overall trip day (1..N). */
    private static final ThreadLocal<Integer> STREAM_DAY_OFFSET = new ThreadLocal<>();
    public static final int MAX_ATTEMPTS = 2;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final RestClient restClient;
    private final RestClient ollamaRestClient;
    private final String openRouterApiKey;
    private final String openRouterModel;
    private final String geminiApiKey;
    private final String geminiModel;
    private final String serviceUrl;
    private final String serviceKey;
    private final String ollamaUrl;
    private final String ollamaModel;
    private final int timeoutSeconds;

    @Autowired
    public AiModelClient(
            @Value("${vietmate.openrouter.api-key:}") String openRouterApiKey,
            @Value("${vietmate.ai.openrouter-model:google/gemini-2.5-flash}") String openRouterModel,
            @Value("${vietmate.gemini.api-key:}") String geminiApiKey,
            @Value("${vietmate.ai.gemini-model:${vietmate.ai.model:gemini-2.5-flash}}") String geminiModel,
            @Value("${vietmate.ai.service-url:}") String serviceUrl,
            @Value("${vietmate.ai.service-key:}") String serviceKey,
            @Value("${vietmate.ai.ollama-url:}") String ollamaUrl,
            @Value("${vietmate.ai.ollama-model:vietmate-itinerary}") String ollamaModel,
            @Value("${vietmate.ai.timeout-seconds:180}") int timeoutSeconds) {
        this(buildDefaultRestClient(timeoutSeconds),
                buildOllamaRestClientForConfig(openRouterApiKey, geminiApiKey, timeoutSeconds),
                openRouterApiKey, openRouterModel,
                geminiApiKey, geminiModel, serviceUrl, serviceKey, ollamaUrl, ollamaModel, timeoutSeconds);
    }

    public AiModelClient(
            RestClient restClient,
            String geminiApiKey,
            String geminiModel,
            String serviceUrl,
            String serviceKey,
            String ollamaUrl,
            String ollamaModel,
            int timeoutSeconds) {
        this(restClient, restClient, "", DEFAULT_OPENROUTER_MODEL,
                geminiApiKey, geminiModel, serviceUrl, serviceKey, ollamaUrl, ollamaModel, timeoutSeconds);
    }

    public AiModelClient(
            RestClient restClient,
            String openRouterApiKey,
            String openRouterModel,
            String geminiApiKey,
            String geminiModel,
            String serviceUrl,
            String serviceKey,
            String ollamaUrl,
            String ollamaModel,
            int timeoutSeconds) {
        this(restClient, restClient, openRouterApiKey, openRouterModel,
                geminiApiKey, geminiModel, serviceUrl, serviceKey, ollamaUrl, ollamaModel, timeoutSeconds);
    }

    private AiModelClient(
            RestClient restClient,
            RestClient ollamaRestClient,
            String openRouterApiKey,
            String openRouterModel,
            String geminiApiKey,
            String geminiModel,
            String serviceUrl,
            String serviceKey,
            String ollamaUrl,
            String ollamaModel,
            int timeoutSeconds) {
        this.restClient = restClient;
        this.ollamaRestClient = ollamaRestClient != null ? ollamaRestClient : restClient;
        this.openRouterApiKey = openRouterApiKey == null ? "" : openRouterApiKey.trim();
        this.openRouterModel = normalizeOpenRouterModel(openRouterModel);
        this.geminiApiKey = geminiApiKey == null ? "" : geminiApiKey.trim();
        this.geminiModel = (geminiModel == null || geminiModel.isBlank()) ? "gemini-2.5-flash" : geminiModel.trim();
        this.serviceUrl = serviceUrl == null ? "" : serviceUrl.trim().replaceAll("/+$", "");
        this.serviceKey = serviceKey == null ? "" : serviceKey.trim();
        String trimmedOllama = ollamaUrl == null ? "" : ollamaUrl.trim().replaceAll("/+$", "");
        this.ollamaUrl = (trimmedOllama.startsWith("http://") || trimmedOllama.startsWith("https://")) ? trimmedOllama
                : "";
        this.ollamaModel = (ollamaModel == null || ollamaModel.isBlank()) ? "vietmate-itinerary" : ollamaModel.trim();
        this.timeoutSeconds = timeoutSeconds <= 0 ? DEFAULT_TIMEOUT_SECONDS : timeoutSeconds;
    }

    public static String normalizeOpenRouterModel(String model) {
        if (model == null || model.isBlank()) {
            return DEFAULT_OPENROUTER_MODEL;
        }
        String trimmed = model.trim();
        if (trimmed.contains("/")) {
            return trimmed;
        }
        String lower = trimmed.toLowerCase();
        if (lower.contains("lite")) {
            return FALLBACK_OPENROUTER_MODEL;
        }
        if (lower.startsWith("gemini-")) {
            return DEFAULT_OPENROUTER_MODEL;
        }
        return "google/" + trimmed;
    }

    private static RestClient buildDefaultRestClient(int timeoutSeconds) {
        int secs = timeoutSeconds <= 0 ? DEFAULT_TIMEOUT_SECONDS : timeoutSeconds;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(Math.min(15, secs)));
        factory.setReadTimeout(Duration.ofSeconds(secs));
        return RestClient.builder().requestFactory(factory).build();
    }

    private static RestClient buildOllamaRestClientForConfig(
            String openRouterApiKey, String geminiApiKey, int timeoutSeconds) {
        int effTimeout = timeoutSeconds <= 0 ? DEFAULT_TIMEOUT_SECONDS : timeoutSeconds;
        boolean hasCloud = (openRouterApiKey != null && !openRouterApiKey.isBlank())
                || (geminiApiKey != null && !geminiApiKey.isBlank());
        return hasCloud ? buildOllamaRestClient(Math.min(effTimeout, OLLAMA_SHARE_SECONDS))
                : buildDefaultRestClient(effTimeout);
    }

    private static RestClient buildOllamaRestClient(int timeoutSeconds) {
        int secs = Math.max(10, timeoutSeconds);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(8));
        factory.setReadTimeout(Duration.ofSeconds(secs));
        return RestClient.builder().requestFactory(factory).build();
    }

    private boolean hasCloudFallback() {
        return !openRouterApiKey.isBlank() || !geminiApiKey.isBlank();
    }

    public boolean isConfigured() {
        return !serviceUrl.isBlank() || !ollamaUrl.isBlank() || !openRouterApiKey.isBlank() || !geminiApiKey.isBlank();
    }

    public int timeoutSeconds() {
        return timeoutSeconds;
    }

    /**
     * Generates a complete or partial itinerary using the fine-tuned prompt
     * contract, validating the output
     * and running one automatic repair round if validation errors are found
     * ({@code service.py::itinerary}).
     */
    public AiItineraryPlan generateItinerary(
            String requestText,
            String province,
            int days,
            long budgetVnd,
            String pace,
            List<CandidatePlace> candidates) {
        return generateItinerary(requestText, province, days, budgetVnd, pace, candidates, 0, null);
    }

    public AiItineraryPlan generateItinerary(
            String requestText,
            String province,
            int days,
            long budgetVnd,
            String pace,
            List<CandidatePlace> candidates,
            int dayOffset,
            AiGenerationProgressListener listener) {
        boolean own = DEADLINE.get() == null;
        if (own) {
            DEADLINE.set(System.currentTimeMillis() + timeoutSeconds * 1000L);
        }
        AiGenerationProgressListener prevListener = PROGRESS_LISTENER.get();
        Integer prevOffset = STREAM_DAY_OFFSET.get();
        if (listener != null) {
            PROGRESS_LISTENER.set(listener);
            STREAM_DAY_OFFSET.set(Math.max(0, dayOffset));
        }
        try {
            return generateItineraryWithinDeadline(requestText, province, days, budgetVnd, pace, candidates);
        } finally {
            if (listener != null) {
                if (prevListener != null) {
                    PROGRESS_LISTENER.set(prevListener);
                } else {
                    PROGRESS_LISTENER.remove();
                }
                if (prevOffset != null) {
                    STREAM_DAY_OFFSET.set(prevOffset);
                } else {
                    STREAM_DAY_OFFSET.remove();
                }
            }
            if (own) {
                DEADLINE.remove();
            }
        }
    }

    private AiItineraryPlan generateItineraryWithinDeadline(
            String requestText,
            String province,
            int days,
            long budgetVnd,
            String pace,
            List<CandidatePlace> candidates) {

        if (!isConfigured()) {
            throw new AiServiceException(
                    "AI model is not configured (missing GEMINI_API_KEY / AI_SERVICE_URL / OLLAMA_URL)");
        }
        if (candidates == null || candidates.isEmpty()) {
            throw new AiServiceException("No candidate places available for province '" + province + "'");
        }

        // If external Python service.py is configured, try it first
        if (!serviceUrl.isBlank()) {
            return callPythonService(requestText, province, days, budgetVnd, pace, candidates);
        }

        // Requirement 2.8 & Task 4: Cap prompt candidates while passing more sights
        // (meals/lodging are added by code)
        List<CandidatePlace> promptCandidates = !ollamaUrl.isBlank()
                ? selectPromptCandidates(candidates, days)
                : selectPromptCandidates(candidates, Math.min(6, days + 1));
        int maxPredict = maxPredictForDays(days);
        int numCtx = numCtxForDays(days);

        long t0 = System.currentTimeMillis();
        String userPrompt = AiPromptBuilder.buildUserPrompt(requestText, days, budgetVnd, promptCandidates);
        boolean[] ollamaFailed = new boolean[] { false };
        String firstRaw = chatWithRetry(List.of(new ChatMessage("user", userPrompt)), maxPredict, numCtx, false,
                ollamaFailed);
        AiItineraryPlan firstPlan;
        List<String> firstErrors;
        try {
            firstPlan = AiPromptBuilder.parsePlan(firstRaw);
            firstPlan = AiPromptBuilder.autoNormalizePlan(firstPlan, days, candidates);
            firstErrors = AiPromptBuilder.validatePlan(firstPlan, days, budgetVnd, pace, candidates);
        } catch (Exception e) {
            firstPlan = null;
            firstErrors = List.of("json: " + e.getMessage());
        }

        AiItineraryPlan bestPlan = firstPlan;
        long elapsedFirstMs = System.currentTimeMillis() - t0;
        checkCancelled();   // DEF-89: no second (repair) request after a cancel
        if (requiresSelfRepair(firstPlan, firstErrors, candidates) && elapsedFirstMs < (timeoutSeconds * 400L)) {
            log.info(
                    "AI itinerary first pass ({} ms) had {} critical validation issue(s): {}; running 1 self-repair round",
                    elapsedFirstMs, firstErrors.size(), firstErrors);
            String repairPrompt = AiPromptBuilder.buildRepairPrompt(firstErrors);
            try {
                String secondRaw = chatWithRetry(List.of(
                        new ChatMessage("user", userPrompt),
                        new ChatMessage("model", firstRaw),
                        new ChatMessage("user", repairPrompt)), maxPredict, Math.max(numCtx, 3072),
                        ollamaFailed[0], null);
                AiItineraryPlan secondPlan = AiPromptBuilder.parsePlan(secondRaw);
                secondPlan = AiPromptBuilder.autoNormalizePlan(secondPlan, days, candidates);
                List<String> secondErrors = AiPromptBuilder.validatePlan(secondPlan, days, budgetVnd, pace, candidates);
                if (secondPlan != null && (bestPlan == null || secondErrors.size() <= firstErrors.size())) {
                    bestPlan = secondPlan;
                }
            } catch (Exception repairEx) {
                if (causedByCancel(repairEx)) {
                    throw new CancellationException("AI request cancelled by user");
                }
                log.warn("AI self-repair round failed ({}), keeping first pass if valid JSON", repairEx.getMessage());
            }
        } else if (!firstErrors.isEmpty()) {
            log.info("AI itinerary first pass ({} ms) had {} auto-fixable note(s) ({}); skipping slow 2nd LLM round",
                    elapsedFirstMs, firstErrors.size(), firstErrors);
        }

        if (bestPlan == null || bestPlan.days().isEmpty()) {
            throw new AiServiceException("AI model did not return a valid JSON itinerary after retry");
        }
        return AiPromptBuilder.enrichWithCandidates(bestPlan, candidates);
    }

    /**
     * Asks the AI model (API-01) to select 3-5 suitable replacement places from the
     * nearby candidate list
     * and explain why each replacement resolves the user's issue (UC044, GBR-19).
     */
    public List<RankedAlternative> rankAlternatives(
            String destination,
            String currentPlaceName,
            String issueDescription,
            List<CandidatePlace> nearbyCandidates,
            int maxSuggestions) {

        if (!isConfigured() || nearbyCandidates == null || nearbyCandidates.isEmpty()) {
            throw new AiServiceException("Cannot rank alternatives: AI model not configured or empty candidate list");
        }

        // DEF-93: live map ids are long (about 100 characters); five of them alone filled the answer limit and the
        // JSON came back cut. The model sees short keys P1, P2… and they are turned back into real ids below.
        Map<String, String> realIds = new java.util.LinkedHashMap<>();
        List<Map<String, Object>> candidateViews = new ArrayList<>();
        for (CandidatePlace c : nearbyCandidates) {
            String key = "P" + (realIds.size() + 1);
            realIds.put(key, c.placeId());
            Map<String, Object> view = new java.util.LinkedHashMap<>(c.toPromptMap());
            view.put("place_id", key);
            candidateViews.add(view);
        }
        String prompt;
        try {
            prompt = "Hoạt động hiện tại: \"" + currentPlaceName + "\" tại " + destination + ".\n"
                    + "Vấn đề cần khắc phục: "
                    + (issueDescription == null ? "Cần tìm địa điểm thay thế phù hợp hơn" : issueDescription) + ".\n"
                    + "Hãy chọn từ 3 đến " + Math.max(3, Math.min(5, maxSuggestions))
                    + " địa điểm thay thế phù hợp nhất từ danh sách ứng viên dưới đây (chỉ chọn place_id có trong danh sách).\n"
                    + "Trả về đúng một đối tượng JSON có cấu trúc: "
                    + "{\"suggestions\": [{\"place_id\": \"...\", \"place_name\": \"...\", \"estimated_cost\": 150000, \"reason\": \"Lý do ngắn gọn bằng tiếng Việt\"}]}.\n"
                    + "Danh sách ứng viên:\n" + MAPPER.writeValueAsString(candidateViews);
        } catch (Exception e) {
            throw new AiServiceException("Failed to build alternatives prompt", e);
        }

        String raw = chatWithRetry(List.of(new ChatMessage("user", prompt)), 700, 4096);
        try {
            String json = AiPromptBuilder.extractJsonObject(raw);
            AlternativesEnvelope env = MAPPER.readValue(json, AlternativesEnvelope.class);
            if (env == null || env.suggestions() == null) {
                return List.of();
            }
            return env.suggestions().stream()
                    .filter(java.util.Objects::nonNull)
                    .map(s -> new RankedAlternative(realIds.getOrDefault(s.placeId(), s.placeId()),
                            s.placeName(), s.estimatedCost(), s.reason()))
                    .toList();
        } catch (Exception e) {
            throw new AiServiceException("Invalid JSON from AI alternatives response: " + e.getMessage(), e);
        }
    }

    /**
     * Executes one chat completion against Ollama (if configured), OpenRouter (if
     * configured), or Gemini API,
     * retrying once on failure (MAX_ATTEMPTS = 2).
     */
    public String chatWithRetry(List<ChatMessage> messages) {
        return chatWithRetry(messages, 1400, 4096);
    }

    public String chatWithRetry(List<ChatMessage> messages, int maxPredictTokens, int numCtx) {
        return chatWithRetry(messages, maxPredictTokens, numCtx, false, null);
    }

    private String chatWithRetry(
            List<ChatMessage> messages, int maxPredictTokens, int numCtx,
            boolean skipOllama, boolean[] ollamaFailedOut) {
        boolean own = DEADLINE.get() == null;
        if (own) {
            DEADLINE.set(System.currentTimeMillis() + timeoutSeconds * 1000L);
        }
        try {
            return chatWithinDeadline(messages, maxPredictTokens, numCtx, skipOllama, ollamaFailedOut);
        } finally {
            if (own) {
                DEADLINE.remove();
            }
        }
    }

    /**
     * Seconds left before the deadline of the current request (AI_TIMEOUT_SECONDS
     * for the whole request).
     */
    private int remainingSeconds() {
        Long d = DEADLINE.get();
        if (d == null) {
            return timeoutSeconds;
        }
        return (int) Math.max(0, (d - System.currentTimeMillis()) / 1000);
    }

    /**
     * Runs a cloud call but gives up when the request deadline passes, so the user
     * never waits beyond AI_TIMEOUT_SECONDS.
     */
    private String withinDeadline(String what, Supplier<String> call) {
        int left = remainingSeconds();
        if (left < 3) {
            throw new AiTimeoutException("No time left for " + what + " (AI_TIMEOUT_SECONDS=" + timeoutSeconds + ")");
        }
        checkCancelled();
        CompletableFuture<String> f = CompletableFuture.supplyAsync(call);
        long end = System.currentTimeMillis() + left * 1000L;
        try {
            // DEF-89: wait in short steps so a cancel by the user ends the wait at once
            while (true) {
                long rest = end - System.currentTimeMillis();
                if (rest <= 0) {
                    f.cancel(true);
                    throw new AiTimeoutException(what + " did not answer within the remaining " + left + "s");
                }
                try {
                    return f.get(Math.min(rest, 500L), TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    if (isCancelled()) {
                        f.cancel(true);
                        throw new CancellationException("AI request cancelled by user");
                    }
                }
            }
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof RuntimeException re) {
                throw re;
            }
            throw new AiServiceException(what + " failed: " + c, c);
        } catch (InterruptedException e) {
            f.cancel(true);
            Thread.currentThread().interrupt();
            throw new CancellationException("AI request cancelled by user");
        }
    }

    /** DEF-89: the request of this thread was cancelled (job cancelled or thread interrupted). */
    private static boolean isCancelled() {
        AiGenerationProgressListener listener = PROGRESS_LISTENER.get();
        return Thread.currentThread().isInterrupted() || (listener != null && listener.isCancelled());
    }

    private static void checkCancelled() {
        if (isCancelled()) {
            throw new CancellationException("AI request cancelled by user");
        }
    }

    private static boolean causedByCancel(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof CancellationException || t instanceof InterruptedException) {
                return true;
            }
        }
        return isCancelled();
    }

    private String chatWithinDeadline(
            List<ChatMessage> messages, int maxPredictTokens, int numCtx,
            boolean skipOllama, boolean[] ollamaFailedOut) {
        if (!skipOllama && !ollamaUrl.isBlank()) {
            AiServiceException lastException = null;
            int ollamaAttempts = hasCloudFallback() ? 1 : MAX_ATTEMPTS;
            for (int attempt = 1; attempt <= ollamaAttempts; attempt++) {
                try {
                    checkCancelled();
                    return callOllama(messages, maxPredictTokens, numCtx);
                } catch (CancellationException ce) {
                    throw ce;   // DEF-89: no retry and no cloud fallback after a cancel
                } catch (AiTimeoutException te) {
                    log.warn("Ollama call timed out after {}s on attempt {}/{}: {}",
                            effectiveOllamaTimeoutSeconds(), attempt, ollamaAttempts, te.getMessage());
                    lastException = te;
                    break;
                } catch (Exception e) {
                    if (causedByCancel(e)) {
                        throw new CancellationException("AI request cancelled by user");
                    }
                    lastException = (e instanceof AiServiceException ase)
                            ? ase
                            : new AiServiceException("AI call attempt " + attempt + " failed: " + e.getMessage(), e);
                    log.warn("AI model call attempt {}/{} failed: {}", attempt, ollamaAttempts, e.getMessage());
                }
            }
            if (ollamaFailedOut != null && ollamaFailedOut.length > 0) {
                ollamaFailedOut[0] = true;
            }
            if (hasCloudFallback()) {
                log.warn("Ollama failed/timed out ({}); falling back immediately to cloud API (OpenRouter/Gemini)",
                        lastException != null ? lastException.getMessage() : "unknown");
            } else {
                throw lastException != null ? lastException
                        : new AiServiceException("AI model failed after " + ollamaAttempts + " attempts");
            }
        }
        if (!openRouterApiKey.isBlank()) {
            try {
                return withinDeadline("OpenRouter", () -> callOpenRouter(messages, maxPredictTokens));
            } catch (AiServiceException e) {
                if (!geminiApiKey.isBlank()) {
                    log.warn("OpenRouter failed ({}), falling back to Gemini direct API", e.getMessage());
                    return withinDeadline("Gemini", () -> callGemini(messages));
                }
                throw e;
            }
        }
        return withinDeadline("Gemini", () -> callGemini(messages));
    }

    @SuppressWarnings("unchecked")
    private AiItineraryPlan callPythonService(
            String requestText,
            String province,
            int days,
            long budgetVnd,
            String pace,
            List<CandidatePlace> candidates) {

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("request", requestText);
        body.put("province", province);
        body.put("days", days);
        body.put("budget_vnd", budgetVnd > 0 ? budgetVnd : 5_000_000L);
        body.put("pace", normalizePace(pace));
        if (candidates != null && !candidates.isEmpty()) {
            body.put("candidates", candidates.stream().map(CandidatePlace::toPromptMap).toList());
        }

        byte[] payload;
        try {
            payload = MAPPER.writeValueAsBytes(body);
        } catch (Exception e) {
            throw new AiServiceException("Failed to serialize request body: " + e.getMessage(), e);
        }

        AiServiceException lastError = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                log.info(
                        "Calling Python AI service at {}/itineraries (attempt {}/{}, province='{}', days={}, timeout={}s)",
                        serviceUrl, attempt, MAX_ATTEMPTS, province, days, timeoutSeconds);
                var reqSpec = restClient.post()
                        .uri(serviceUrl + "/itineraries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .contentLength(payload.length)
                        .header("ngrok-skip-browser-warning", "true");
                if (!serviceKey.isBlank()) {
                    reqSpec = reqSpec.header("X-Service-Key", serviceKey);
                }
                org.springframework.http.ResponseEntity<byte[]> entity = reqSpec
                        .body(payload)
                        .retrieve()
                        .onStatus(s -> s.value() == 422 || s.isError(), (rq, rs) -> {
                        })
                        .toEntity(byte[].class);

                int status = entity.getStatusCode().value();
                byte[] rawBytes = entity.getBody();
                String rawText = rawBytes == null ? ""
                        : new String(rawBytes, java.nio.charset.StandardCharsets.UTF_8).trim();

                if (status == 408 || status == 504) {
                    throw new AiTimeoutException("Python AI service gateway timed out (HTTP " + status + ")");
                }
                if (status == 200 || status == 422) {
                    if (rawText.isEmpty()) {
                        throw new AiServiceException("Empty body from Python AI service (HTTP " + status + ")");
                    }
                    Map<String, Object> response = MAPPER.readValue(
                            rawText, new TypeReference<Map<String, Object>>() {
                            });
                    if (response != null && response.get("itinerary") != null) {
                        log.info("Python AI service responded (HTTP {}, engine={}, model={})",
                                status, response.get("engine"), response.get("model"));
                        String itJson = MAPPER.writeValueAsString(response.get("itinerary"));
                        AiItineraryPlan plan = MAPPER.readValue(itJson, AiItineraryPlan.class);
                        if (plan != null && plan.days() != null && !plan.days().isEmpty()) {
                            return AiPromptBuilder.enrichWithCandidates(plan, candidates);
                        }
                    }
                    throw new AiServiceException("Empty itinerary from Python AI service");
                }
                String preview = rawText.length() > 180 ? rawText.substring(0, 180) + "..." : rawText;
                throw new AiServiceException("Python AI service returned HTTP " + status
                        + (preview.isEmpty() ? "" : ": " + preview.replaceAll("\\s+", " ")));
            } catch (Exception e) {
                if (isSocketTimeout(e)) {
                    AiTimeoutException te = new AiTimeoutException(
                            "Python AI service timed out after " + timeoutSeconds + "s: " + e.getMessage(), e);
                    log.warn("Python AI service socket read timeout ({}s) — skipping duplicate slow retry",
                            timeoutSeconds);
                    throw te;
                }
                lastError = (e instanceof AiServiceException ase)
                        ? ase
                        : new AiServiceException("Python AI service call failed: " + e.getMessage(), e);
                log.warn("Python AI service attempt {}/{} failed: {}", attempt, MAX_ATTEMPTS, e.getMessage());
            }
        }
        throw lastError;
    }

    private static boolean isSocketTimeout(Throwable t) {
        if (t instanceof AiServiceException) {
            return false;
        }
        Throwable cur = t;
        while (cur != null) {
            if (cur instanceof java.net.SocketTimeoutException
                    || cur instanceof java.net.http.HttpTimeoutException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    /**
     * Output token budget for the fine-tuned model. A full day of the trained JSON
     * format takes
     * about 450 tokens; the old budget (260 + 220 per day) cut 3-day plans in the
     * middle of the JSON,
     * so every Ollama answer was dropped and the fallback planner ran instead.
     */
    static int maxPredictForDays(int days) {
        int d = Math.max(1, days);
        return Math.min(5000, 400 + d * 480);
    }

    /**
     * Quantized context window buckets (4096 / 6144 / 8192) so Ollama keeps the KV-cache hot and reuses
     * the fixed {@code SYSTEM_PROMPT} prefix across consecutive requests instead of reallocating context.
     */
    static int numCtxForDays(int days) {
        int needed = 2048 + maxPredictForDays(days);
        if (needed <= 4096) {
            return 4096;
        }
        if (needed <= 6144) {
            return 6144;
        }
        return 8192;
    }

    /**
     * Selects candidates passed into the LLM prompt: since meals and overnight
     * lodging are now added
     * as fixed cards by {@code FixedSlotScheduleHelper}, reserve almost all prompt
     * slots for sightseeing
     * places (grouped by area) and keep at most 1–2 restaurants.
     */
    static List<CandidatePlace> selectPromptCandidates(List<CandidatePlace> candidates, int days) {
        if (candidates == null) {
            return List.of();
        }
        int target = Math.min(candidates.size(), Math.max(12, Math.max(1, days) * 5 + 5));
        if (candidates.size() <= target) {
            return candidates;
        }
        int hotelQuota = candidates.stream().anyMatch(CandidatePlace::isLodging) ? 1 : 0;
        int foodQuota = candidates.stream().anyMatch(CandidatePlace::isRestaurant)
                ? Math.min(2, Math.max(1, target / 10))
                : 0;
        int sightQuota = Math.max(8, target - foodQuota - hotelQuota);
        List<CandidatePlace> sights = new ArrayList<>();
        List<CandidatePlace> foods = new ArrayList<>();
        List<CandidatePlace> hotels = new ArrayList<>();
        List<CandidatePlace> overflow = new ArrayList<>();
        for (CandidatePlace c : candidates) {
            if ("HOTEL".equalsIgnoreCase(c.placeTypeCode()) || "LODGING".equalsIgnoreCase(c.placeTypeCode())) {
                if (hotels.size() < hotelQuota) {
                    hotels.add(c);
                } else {
                    overflow.add(c);
                }
            } else if (c.isRestaurant()) {
                if (foods.size() < foodQuota) {
                    foods.add(c);
                } else {
                    overflow.add(c);
                }
            } else {
                if (sights.size() < sightQuota) {
                    sights.add(c);
                } else {
                    overflow.add(c);
                }
            }
        }
        List<CandidatePlace> selected = new ArrayList<>(target);
        selected.addAll(sights);
        selected.addAll(foods);
        selected.addAll(hotels);
        for (CandidatePlace extra : overflow) {
            if (selected.size() >= target) {
                break;
            }
            selected.add(extra);
        }
        return selected;
    }

    /**
     * Determines whether validation findings justify a second full LLM round.
     * Note: time-window / overlap / duplicate-visit / cost arithmetic issues are
     * deterministically fixed in Java
     * (< 1 ms) by {@link AiPromptBuilder#autoNormalizePlan} and
     * {@code AiItineraryServiceImpl}, so a slow 2nd LLM pass
     * is ONLY triggered when JSON is broken, days are missing, or an activity
     * references an invented ungrounded place.
     */
    static boolean requiresSelfRepair(
            AiItineraryPlan plan,
            List<String> errors,
            List<CandidatePlace> candidates) {
        if (plan == null || plan.days() == null || plan.days().isEmpty()) {
            return true;
        }
        if (errors == null || errors.isEmpty()) {
            return false;
        }
        java.util.Set<String> knownNames = new java.util.HashSet<>();
        if (candidates != null) {
            for (CandidatePlace c : candidates) {
                if (c.name() != null) {
                    knownNames.add(c.name().trim().toLowerCase(java.util.Locale.ROOT));
                }
            }
        }
        // Check if any activity has an ungrounded place that cannot even be matched by
        // canonical name
        for (AiItineraryPlan.PlanDay d : plan.days()) {
            if (d.activities() == null || d.activities().isEmpty()) {
                return true;
            }
            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                boolean idMatch = candidates != null && candidates.stream()
                        .anyMatch(c -> c.placeId() != null && c.placeId().equals(a.placeId()));
                boolean nameMatch = a.placeName() != null
                        && knownNames.contains(a.placeName().trim().toLowerCase(java.util.Locale.ROOT));
                if (!idMatch && !nameMatch) {
                    return true;
                }
            }
        }
        for (String err : errors) {
            if (err.startsWith("json:")
                    || err.equals("missing days")
                    || err.startsWith("days: expected")) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private String callOllama(List<ChatMessage> messages, int maxPredictTokens, int numCtx) {
        List<Map<String, String>> ollamaMsgs = new ArrayList<>();
        ollamaMsgs.add(Map.of("role", "system", "content", AiPromptBuilder.SYSTEM_PROMPT));
        for (ChatMessage m : messages) {
            String role = "model".equalsIgnoreCase(m.role()) ? "assistant" : m.role();
            ollamaMsgs.add(Map.of("role", role, "content", m.text()));
        }
        int effectivePredict = maxPredictTokens > 0 ? maxPredictTokens : 1400;
        int effectiveCtx = numCtx > 0 ? numCtx : 4096;
        Map<String, Object> body = Map.of(
                "model", ollamaModel,
                "messages", ollamaMsgs,
                "stream", true,
                "format", "json",
                "keep_alive", "24h",
                "options", Map.of(
                        "temperature", 0.2,
                        "num_ctx", effectiveCtx,
                        "num_predict", effectivePredict));

        int ollamaTimeoutSecs = effectiveOllamaTimeoutSeconds();
        long startMs = System.currentTimeMillis();
        log.info("Calling Ollama model '{}' at {}/api/chat (stream=true, num_ctx={}, num_predict={}, timeout={}s)",
                ollamaModel, ollamaUrl, effectiveCtx, effectivePredict, ollamaTimeoutSecs);
        try {
            int[] chunkCounter = new int[] { 0 };
            String content = ollamaRestClient.post()
                    .uri(ollamaUrl + "/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_NDJSON, MediaType.APPLICATION_JSON)
                    .header("User-Agent", "VietMate-AI/1.0")
                    .header("ngrok-skip-browser-warning", "true")
                    .body(body)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 408 || status == 504 || status == 524) {
                            throw new AiTimeoutException(
                                    "Ollama gateway timed out (HTTP " + status + ") after "
                                            + ((System.currentTimeMillis() - startMs) / 1000) + "s");
                        }
                        if (response.getStatusCode().isError()) {
                            String errBody = "";
                            try (var errStream = response.getBody()) {
                                if (errStream != null) {
                                    errBody = new String(errStream.readAllBytes(),
                                            java.nio.charset.StandardCharsets.UTF_8).trim();
                                }
                            } catch (Exception ignored) {
                            }
                            throw new AiServiceException("Ollama returned HTTP " + status
                                    + (errBody.isEmpty() ? "" : ": " + errBody));
                        }
                        StringBuilder sb = new StringBuilder();
                        AiGenerationProgressListener progressListener = PROGRESS_LISTENER.get();
                        int dayOffset = STREAM_DAY_OFFSET.get() == null ? 0 : STREAM_DAY_OFFSET.get();
                        IncrementalDayExtractor dayExtractor = progressListener == null ? null
                                : new IncrementalDayExtractor(ev -> progressListener.onDayReady(
                                        ev.dayNumber() + dayOffset, ev.theme(), ev.activities()));
                        try (var reader = new java.io.BufferedReader(
                                new java.io.InputStreamReader(response.getBody(),
                                        java.nio.charset.StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) {
                                checkCancelled();   // DEF-89: stop reading the stream once the user cancelled
                                String trimmed = line.trim();
                                if (trimmed.isEmpty()) {
                                    continue;
                                }
                                Map<String, Object> frame = MAPPER.readValue(
                                        trimmed, new TypeReference<Map<String, Object>>() {
                                        });
                                if (frame.get("error") != null) {
                                    throw new AiServiceException("Ollama error: " + frame.get("error"));
                                }
                                if (frame.get("message") instanceof Map<?, ?> msgMap) {
                                    Object piece = msgMap.get("content");
                                    if (piece != null) {
                                        String text = piece.toString();
                                        sb.append(text);
                                        chunkCounter[0]++;
                                        if (dayExtractor != null) {
                                            dayExtractor.feed(text);
                                        }
                                    }
                                } else if (frame.get("response") != null) {
                                    String text = frame.get("response").toString();
                                    sb.append(text);
                                    chunkCounter[0]++;
                                    if (dayExtractor != null) {
                                        dayExtractor.feed(text);
                                    }
                                }
                                if (Boolean.TRUE.equals(frame.get("done"))) {
                                    if ("length".equals(frame.get("done_reason"))) {
                                        log.warn("Ollama stopped at num_predict={} before the JSON was complete",
                                                effectivePredict);
                                    }
                                    break;
                                }
                                // The read timeout only limits the gap between two chunks of a stream,
                                // so the whole answer gets its own deadline (AI_TIMEOUT_SECONDS).
                                long elapsed = System.currentTimeMillis() - startMs;
                                if (elapsed > ollamaTimeoutSecs * 1000L) {
                                    throw new AiTimeoutException("Ollama stream exceeded " + ollamaTimeoutSecs
                                            + "s (" + chunkCounter[0] + " chunks received)");
                                }
                            }
                        }
                        return sb.toString();
                    });

            if (content == null || content.isBlank()) {
                throw new AiServiceException("Blank content from Ollama model " + ollamaModel);
            }
            long elapsedMs = System.currentTimeMillis() - startMs;
            log.info("Ollama model '{}' responded in {} ms ({} chars across {} stream chunk(s))",
                    ollamaModel, elapsedMs, content.length(), chunkCounter[0]);
            return content;
        } catch (AiServiceException e) {
            throw e;
        } catch (RestClientException e) {
            if (isSocketTimeout(e)) {
                throw new AiTimeoutException(
                        "Ollama call timed out after " + ollamaTimeoutSecs + "s: " + e.getMessage(),
                        e);
            }
            throw new AiServiceException("Ollama call failed: " + e.getMessage(), e);
        }
    }

    private int effectiveOllamaTimeoutSeconds() {
        int share = hasCloudFallback() ? Math.min(timeoutSeconds, OLLAMA_SHARE_SECONDS) : timeoutSeconds;
        return Math.max(1, Math.min(share, remainingSeconds()));
    }

    @SuppressWarnings("unchecked")
    private String callOpenRouter(List<ChatMessage> messages, int maxPredictTokens) {
        if (openRouterApiKey.isBlank()) {
            throw new AiServiceException("OPEN_ROUTER_KEY is not set");
        }
        List<Map<String, String>> oaMsgs = new ArrayList<>();
        oaMsgs.add(Map.of("role", "system", "content", AiPromptBuilder.SYSTEM_PROMPT));
        for (ChatMessage m : messages) {
            String role = "model".equalsIgnoreCase(m.role()) ? "assistant" : m.role();
            oaMsgs.add(Map.of("role", role, "content", m.text()));
        }

        List<String> modelChain = new ArrayList<>();
        modelChain.add(openRouterModel);
        if (!modelChain.contains(FALLBACK_OPENROUTER_MODEL)) {
            modelChain.add(FALLBACK_OPENROUTER_MODEL);
        }

        int effectiveMaxTokens = Math.min(8192, Math.max(3200, maxPredictTokens));
        AiServiceException lastErr = null;
        for (String modelName : modelChain) {
            Map<String, Object> body = Map.of(
                    "model", modelName,
                    "messages", oaMsgs,
                    "temperature", 0.25,
                    "max_tokens", effectiveMaxTokens,
                    "response_format", Map.of("type", "json_object"));
            try {
                Map<String, Object> res = restClient.post()
                        .uri(OPENROUTER_CHAT_URL)
                        .header("Authorization", "Bearer " + openRouterApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {
                        });
                if (res == null || !(res.get("choices") instanceof List<?> choices) || choices.isEmpty()) {
                    throw new AiServiceException("OpenRouter returned no choices");
                }
                Object firstChoice = choices.get(0);
                if (!(firstChoice instanceof Map<?, ?> choiceMap)
                        || !(choiceMap.get("message") instanceof Map<?, ?> msgMap)) {
                    throw new AiServiceException("OpenRouter choice has no message");
                }
                Object content = msgMap.get("content");
                if (content == null || content.toString().isBlank()) {
                    throw new AiServiceException("OpenRouter returned empty content");
                }
                return content.toString();
            } catch (Exception e) {
                lastErr = (e instanceof AiServiceException ase)
                        ? ase
                        : new AiServiceException("OpenRouter API call (" + modelName + ") failed: " + e.getMessage(),
                                e);
                log.debug("OpenRouter model '{}' failed ({}), trying next fallback if available", modelName,
                        e.getMessage());
            }
        }
        throw lastErr != null ? lastErr : new AiServiceException("All OpenRouter models failed");
    }

    @SuppressWarnings("unchecked")
    private String callGemini(List<ChatMessage> messages) {
        if (geminiApiKey.isBlank()) {
            throw new AiServiceException("GEMINI_API_KEY is not set");
        }
        List<Map<String, Object>> contents = messages.stream()
                .map(m -> Map.<String, Object>of(
                        "role", m.role(),
                        "parts", List.of(Map.of("text", m.text()))))
                .toList();

        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", AiPromptBuilder.SYSTEM_PROMPT))),
                "contents", contents,
                "generationConfig", Map.of(
                        "temperature", 0.4,
                        "responseMimeType", "application/json"));

        List<String> modelChain = new ArrayList<>();
        modelChain.add(geminiModel);
        if (!modelChain.contains("gemini-3.5-flash-lite")) {
            modelChain.add("gemini-3.5-flash-lite");
        }

        AiServiceException lastErr = null;
        for (String modelName : modelChain) {
            String url = GEMINI_BASE_URL + "/models/" + modelName + ":generateContent";
            try {
                Map<String, Object> res = restClient.post()
                        .uri(url)
                        .header("x-goog-api-key", geminiApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {
                        });
                if (res == null || !(res.get("candidates") instanceof List<?> cands) || cands.isEmpty()) {
                    throw new AiServiceException("Gemini returned no candidates");
                }
                Object firstCand = cands.get(0);
                if (!(firstCand instanceof Map<?, ?> candMap)
                        || !(candMap.get("content") instanceof Map<?, ?> contentMap)) {
                    throw new AiServiceException("Gemini candidate has no content");
                }
                Object partsObj = contentMap.get("parts");
                if (!(partsObj instanceof List<?> parts) || parts.isEmpty()) {
                    throw new AiServiceException("Gemini content has no parts");
                }
                StringBuilder sb = new StringBuilder();
                for (Object part : parts) {
                    if (part instanceof Map<?, ?> pMap && !Boolean.TRUE.equals(pMap.get("thought"))) {
                        Object text = pMap.get("text");
                        if (text != null) {
                            sb.append(text);
                        }
                    }
                }
                if (sb.isEmpty()) {
                    throw new AiServiceException("Gemini returned empty text");
                }
                return sb.toString();
            } catch (Exception e) {
                lastErr = (e instanceof AiServiceException ase)
                        ? ase
                        : new AiServiceException("Gemini API call (" + modelName + ") failed: " + e.getMessage(), e);
                log.debug("Gemini model '{}' failed ({}), trying next fallback if available", modelName,
                        e.getMessage());
            }
        }
        throw lastErr != null ? lastErr : new AiServiceException("All Gemini models failed");
    }

    public static String normalizePace(String styleOrPace) {
        if (styleOrPace == null) {
            return "NORMAL";
        }
        return switch (styleOrPace.trim().toUpperCase()) {
            case "RELAXED" -> "RELAXED";
            case "ADVENTUROUS", "PACKED" -> "PACKED";
            default -> "NORMAL";
        };
    }

    public record ChatMessage(String role, String text) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RankedAlternative(
            @JsonProperty("place_id") String placeId,
            @JsonProperty("place_name") String placeName,
            @JsonProperty("estimated_cost") Long estimatedCost,
            String reason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AlternativesEnvelope(List<RankedAlternative> suggestions) {
    }
}
