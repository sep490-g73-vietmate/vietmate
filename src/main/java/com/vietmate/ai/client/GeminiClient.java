package com.vietmate.ai.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.vietmate.ai.config.AiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Calls Gemini on Vertex AI (API-01). The same code works for the base model and for the
 * fine-tuned model: only GEMINI_MODEL in .env changes. The answer is asked as JSON
 * (responseMimeType application/json); parsing and checking happen in the service layer.
 */
@Component
public class GeminiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);

    /** One turn of the conversation sent to Gemini. */
    public record Message(Role role, String text) {
        public static Message user(String text) { return new Message(Role.USER, text); }
        public static Message model(String text) { return new Message(Role.MODEL, text); }
    }

    public enum Role { USER, MODEL }

    /** Waits between attempts; replaced in unit tests. */
    interface Sleeper { void sleep(long millis) throws InterruptedException; }

    private final RestClient restClient;
    private final AiProperties properties;
    private final AccessTokenProvider tokenProvider;
    private Sleeper sleeper = Thread::sleep;

    public GeminiClient(@Qualifier("vertexRestClient") RestClient restClient, AiProperties properties,
                        AccessTokenProvider tokenProvider) {
        this.restClient = restClient;
        this.properties = properties;
        this.tokenProvider = tokenProvider;
    }

    void setSleeper(Sleeper sleeper) {
        this.sleeper = sleeper;
    }

    /**
     * Sends the system instruction and the conversation, returns the model's text.
     *
     * @throws AiClientException when Vertex AI is not configured, keeps failing after the retries,
     *                           or returns no text (for example blocked by safety filters)
     */
    public String generate(String systemInstruction, List<Message> messages) {
        if (!properties.configured()) {
            throw new AiClientException("GCP_PROJECT_ID / GEMINI_MODEL are not set", false);
        }
        Map<String, Object> body = requestBody(systemInstruction, messages);
        int attempts = properties.maxRetries() + 1;
        AiClientException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return extractText(call(body));
            } catch (AiClientException e) {
                last = e;
                if (!e.retryable() || attempt == attempts) {
                    break;
                }
                log.warn("Gemini attempt {}/{} failed: {}", attempt, attempts, e.getMessage());
                pause(1000L * attempt);
            }
        }
        throw last;
    }

    private GenerateResponse call(Map<String, Object> body) {
        try {
            return restClient.post().uri(properties.generateContentUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", "Bearer " + tokenProvider.accessToken())
                    .body(body)
                    .retrieve()
                    .body(GenerateResponse.class);
        } catch (HttpStatusCodeException e) {
            int status = e.getStatusCode().value();
            boolean retryable = status == 429 || status >= 500;
            throw new AiClientException("Vertex AI returned " + status + ": " + e.getResponseBodyAsString(), e, retryable);
        } catch (ResourceAccessException e) {
            throw new AiClientException("Vertex AI did not answer in time: " + e.getMessage(), e, true);
        } catch (RestClientException e) {
            throw new AiClientException("Vertex AI call failed: " + e.getMessage(), e, false);
        }
    }

    Map<String, Object> requestBody(String systemInstruction, List<Message> messages) {
        List<Map<String, Object>> contents = new ArrayList<>();
        for (Message m : messages) {
            contents.add(Map.of("role", m.role() == Role.USER ? "user" : "model",
                    "parts", List.of(Map.of("text", m.text()))));
        }
        return Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
                "contents", contents,
                "generationConfig", Map.of(
                        "temperature", properties.temperature(),
                        "responseMimeType", "application/json"));
    }

    static String extractText(GenerateResponse response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            throw new AiClientException("Gemini returned no candidates", true);
        }
        Candidate candidate = response.candidates().get(0);
        String text = candidate.content() == null || candidate.content().parts() == null ? ""
                : candidate.content().parts().stream()
                        .map(Part::text).filter(t -> t != null).collect(Collectors.joining());
        if (text.isBlank()) {
            throw new AiClientException("Gemini returned no text (finishReason " + candidate.finishReason() + ")",
                    !"SAFETY".equals(candidate.finishReason()));
        }
        return text;
    }

    private void pause(long millis) {
        try {
            sleeper.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiClientException("Interrupted while waiting to retry", e, false);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GenerateResponse(List<Candidate> candidates) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Candidate(Content content, String finishReason) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Content(String role, List<Part> parts) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Part(String text) { }
}
