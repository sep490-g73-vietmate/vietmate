package com.vietmate.ai.client;

import com.vietmate.ai.client.GeminiClient.Message;
import com.vietmate.ai.config.AiProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiClientTest {

    private static final String BASE_URL = "https://us-central1-aiplatform.googleapis.com/v1/projects/p1/locations/"
            + "us-central1/publishers/google/models/gemini-x:generateContent";
    private static final String ANSWER = """
            {"candidates":[{"content":{"role":"model","parts":[{"text":"{\\"days\\":[]}"}]},"finishReason":"STOP"}]}""";

    private MockRestServiceServer server;
    private GeminiClient client;

    private GeminiClient clientFor(AiProperties props) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        GeminiClient c = new GeminiClient(builder.build(), props, () -> "token-1");
        c.setSleeper(ms -> { });
        return c;
    }

    @BeforeEach
    void setUp() {
        client = clientFor(new AiProperties("p1", "us-central1", "gemini-x", 0.4, 60, 2));
    }

    @Test
    @DisplayName("Sends system instruction, conversation and JSON mode with a bearer token")
    void success() {
        server.expect(once(), requestTo(BASE_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"responseMimeType\":\"application/json\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"systemInstruction\"")))
                .andRespond(withSuccess(ANSWER, MediaType.APPLICATION_JSON));

        String text = client.generate("luật", List.of(Message.user("Điểm đến: Đà Lạt")));

        assertThat(text).isEqualTo("{\"days\":[]}");
        server.verify();
    }

    @Test
    @DisplayName("A 503 answer is retried, then the next answer is used")
    void retriesServerError() {
        server.expect(once(), requestTo(BASE_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(once(), requestTo(BASE_URL)).andRespond(withSuccess(ANSWER, MediaType.APPLICATION_JSON));

        assertThat(client.generate("luật", List.of(Message.user("x")))).isEqualTo("{\"days\":[]}");
        server.verify();
    }

    @Test
    @DisplayName("Gives up after maxRetries + 1 attempts")
    void givesUp() {
        server.expect(times(3), requestTo(BASE_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> client.generate("luật", List.of(Message.user("x"))))
                .isInstanceOf(AiClientException.class).hasMessageContaining("429");
        server.verify();
    }

    @Test
    @DisplayName("A 400 answer is not retried")
    void badRequestNotRetried() {
        server.expect(once(), requestTo(BASE_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> client.generate("luật", List.of(Message.user("x"))))
                .isInstanceOfSatisfying(AiClientException.class, e -> assertThat(e.retryable()).isFalse());
        server.verify();
    }

    @Test
    @DisplayName("A fine-tuned endpoint name is called directly")
    void tunedEndpointUrl() {
        String endpoint = "projects/p1/locations/us-central1/endpoints/123";
        GeminiClient tuned = clientFor(new AiProperties("p1", "us-central1", endpoint, 0.4, 60, 0));
        server.expect(once(), requestTo("https://us-central1-aiplatform.googleapis.com/v1/" + endpoint + ":generateContent"))
                .andRespond(withSuccess(ANSWER, MediaType.APPLICATION_JSON));

        tuned.generate("luật", List.of(Message.user("x")));
        server.verify();
    }

    @Test
    @DisplayName("Missing configuration fails fast without calling Vertex AI")
    void notConfigured() {
        GeminiClient empty = clientFor(new AiProperties("", null, "", null, null, null));

        assertThatThrownBy(() -> empty.generate("luật", List.of(Message.user("x"))))
                .isInstanceOf(AiClientException.class).hasMessageContaining("GEMINI_MODEL");
    }

    @Test
    @DisplayName("An answer blocked by safety filters is not retried")
    void safetyBlocked() {
        GeminiClient.GenerateResponse blocked = new GeminiClient.GenerateResponse(
                List.of(new GeminiClient.Candidate(null, "SAFETY")));

        assertThatThrownBy(() -> GeminiClient.extractText(blocked))
                .isInstanceOfSatisfying(AiClientException.class, e -> assertThat(e.retryable()).isFalse());
    }
}
