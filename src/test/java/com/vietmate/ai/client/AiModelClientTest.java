package com.vietmate.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Unit tests for API-01 AiModelClient (JSON mode, 60s timeout, retry once, self-repair round).
 */
class AiModelClientTest {

    private List<CandidatePlace> sampleCandidates() {
        return List.of(
                new CandidatePlace("dl_01", "Quảng trường Lâm Viên", "điểm tham quan", "ATTRACTION", "Lâm Đồng",
                        "Đà Lạt", "Biểu tượng", "06:00-22:00", 11.9404, 108.4368, BigDecimal.ZERO, new BigDecimal("4.6")),
                new CandidatePlace("dl_02", "Nhà hàng Cơm Niêu", "nhà hàng, quán ăn", "RESTAURANT", "Lâm Đồng",
                        "Đà Lạt", "Cơm ngon", "10:00-21:00", 11.9420, 108.4400, new BigDecimal("150000"), new BigDecimal("4.5"))
        );
    }

    @Test
    void cloudCallThatOutlivesTheRequestDeadlineEndsAsTimeout() {
        // AI_TIMEOUT_SECONDS bounds the whole request: a cloud model that answers too late is abandoned
        RestClient.Builder builder = RestClient.builder().requestInterceptor((req, body, exec) -> {
            try {
                Thread.sleep(6000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return exec.execute(req, body);
        });
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(org.springframework.test.web.client.ExpectedCount.manyTimes(),
                        org.springframework.test.web.client.match.MockRestRequestMatchers.anything())
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        AiModelClient client = new AiModelClient(
                builder.build(), "gemini-key", "gemini-2.5-flash", "", "", "", "vietmate-itinerary", 3);

        long t0 = System.currentTimeMillis();
        assertThatThrownBy(() -> client.chatWithRetry(List.of(new AiModelClient.ChatMessage("user", "xin chào"))))
                .isInstanceOf(AiTimeoutException.class);
        assertThat(System.currentTimeMillis() - t0).isLessThan(5500);
    }

    @Test
    void generateItineraryRetriesOnceOnServerErrorAndParsesJson() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String serviceResponse = """
                {
                  "itinerary": {
                    "title": "Đà Lạt 1 ngày",
                    "summary": "Lịch trình khám phá Đà Lạt",
                    "days": [
                      {
                        "day": 1,
                        "theme": "Trung tâm Đà Lạt",
                        "activities": [
                          {
                            "session": "MORNING",
                            "start_time": "08:00",
                            "end_time": "09:30",
                            "place_id": "dl_01",
                            "place_name": "Quảng trường Lâm Viên",
                            "estimated_cost": 0,
                            "reason": "Điểm mở đầu"
                          }
                        ]
                      }
                    ],
                    "total_estimated_cost": 0,
                    "notes": ["Mang áo ấm"]
                  }
                }
                """;

        // Attempt 1 fails with 503, Attempt 2 succeeds (API-01 retry requirement)
        server.expect(once(), requestTo("http://localhost:8001/itineraries"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        server.expect(once(), requestTo("http://localhost:8001/itineraries"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(serviceResponse, MediaType.APPLICATION_JSON));

        AiModelClient client = new AiModelClient(
                builder.build(), "", "gemini-2.5-flash", "http://localhost:8001", "secret", "", "vietmate-itinerary", 60);

        AiItineraryPlan plan = client.generateItinerary(
                "Chuyến Đà Lạt", "Lâm Đồng", 1, 2000000L, "NORMAL", sampleCandidates());
        assertThat(plan.title()).isEqualTo("Đà Lạt 1 ngày");
        assertThat(plan.days()).hasSize(1);
        assertThat(plan.days().get(0).activities()).hasSize(1);
        assertThat(plan.days().get(0).activities().get(0).placeId()).isEqualTo("dl_01");
        server.verify();
    }

    @Test
    void generateItineraryRunsOneSelfRepairRoundWhenValidationFails() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String brokenJson = """
                {"title":"Đà Lạt","summary":"S","days":[{"day":1,"theme":"T","activities":[{"session":"MORNING","start_time":"08:00","end_time":"09:30","place_id":"wrong_id","place_name":"Sai","estimated_cost":0,"reason":"R"}]}],"total_estimated_cost":0,"notes":[]}
                """;
        String repairedJson = """
                {"title":"Đà Lạt","summary":"S","days":[{"day":1,"theme":"T","activities":[{"session":"MORNING","start_time":"08:00","end_time":"09:30","place_id":"dl_01","place_name":"Quảng trường Lâm Viên","estimated_cost":0,"reason":"R"}]}],"total_estimated_cost":0,"notes":[]}
                """;

        // First call returns ungrounded place_id
        server.expect(once(), requestTo(startsWith("http://localhost:11434/api/chat")))
                .andRespond(withSuccess("{\"message\":{\"content\":" + new ObjectMapper().valueToTree(brokenJson) + "}}", MediaType.APPLICATION_JSON));
        // Second call (self-repair) returns fixed plan
        server.expect(once(), requestTo(startsWith("http://localhost:11434/api/chat")))
                .andRespond(withSuccess("{\"message\":{\"content\":" + new ObjectMapper().valueToTree(repairedJson) + "}}", MediaType.APPLICATION_JSON));

        AiModelClient client = new AiModelClient(
                builder.build(), "", "gemini-2.5-flash", "", "", "http://localhost:11434", "vietmate-itinerary", 60);

        AiItineraryPlan plan = client.generateItinerary(
                "Prompt", "Lâm Đồng", 1, 2000000L, "NORMAL", sampleCandidates());

        assertThat(plan.days().get(0).activities().get(0).placeId()).isEqualTo("dl_01");
        server.verify();
    }

    @Test
    void generateItineraryThrowsAiServiceExceptionAfterTwoFailedAttempts() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(once(), requestTo("http://localhost:8001/itineraries"))
                .andRespond(withStatus(HttpStatus.GATEWAY_TIMEOUT));
        server.expect(once(), requestTo("http://localhost:8001/itineraries"))
                .andRespond(withStatus(HttpStatus.GATEWAY_TIMEOUT));

        AiModelClient client = new AiModelClient(
                builder.build(), "", "gemini-2.5-flash", "http://localhost:8001", "", "", "", 60);

        assertThatThrownBy(() -> client.generateItinerary("Prompt", "Lâm Đồng", 1, 2000000L, "NORMAL", sampleCandidates()))
                .isInstanceOf(AiServiceException.class);
        server.verify();
    }

    @Test
    void rankAlternativesParsesSuggestionsFromModel() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String suggestionsJson = """
                {"suggestions":[{"place_id":"dl_02","place_name":"Nhà hàng Cơm Niêu","estimated_cost":150000,"reason":"Đang mở cửa và gần điểm trước"}]}
                """;
        server.expect(once(), requestTo(startsWith("http://localhost:11434/api/chat")))
                .andRespond(withSuccess("{\"message\":{\"content\":" + new ObjectMapper().valueToTree(suggestionsJson) + "}}", MediaType.APPLICATION_JSON));

        AiModelClient client = new AiModelClient(
                builder.build(), "", "", "", "", "http://localhost:11434", "vietmate-itinerary", 60);

        List<AiModelClient.RankedAlternative> ranked = client.rankAlternatives(
                "Đà Lạt", "Quán Cũ", "Quán đóng cửa", sampleCandidates(), 3);
        assertThat(ranked).hasSize(1);
        assertThat(ranked.get(0).placeId()).isEqualTo("dl_02");
        assertThat(ranked.get(0).reason()).contains("Đang mở cửa");
    }

    @Test
    void generateItineraryCallsOpenRouterFirstWhenOpenRouterKeyIsConfigured() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String planJson = """
                {"title":"Đà Lạt OpenRouter","summary":"Lịch trình qua OpenRouter","days":[{"day":1,"theme":"Ngày 1","activities":[{"session":"MORNING","start_time":"08:00","end_time":"09:30","place_id":"dl_01","place_name":"Quảng trường Lâm Viên","estimated_cost":0,"reason":"Mở đầu"}]}],"total_estimated_cost":0,"notes":[]}
                """;
        String openRouterResponse = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":"
                + new ObjectMapper().valueToTree(planJson) + "}}]}";

        server.expect(once(), requestTo(AiModelClient.OPENROUTER_CHAT_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-or-key"))
                .andRespond(withSuccess(openRouterResponse, MediaType.APPLICATION_JSON));

        AiModelClient client = new AiModelClient(
                builder.build(), "test-or-key", "google/gemini-2.5-flash",
                "test-gemini-key", "gemini-2.5-flash", "", "", "", "vietmate-itinerary", 60);

        AiItineraryPlan plan = client.generateItinerary(
                "Chuyến Đà Lạt", "Lâm Đồng", 1, 2000000L, "NORMAL", sampleCandidates());

        assertThat(plan.title()).isEqualTo("Đà Lạt OpenRouter");
        assertThat(plan.days()).hasSize(1);
        assertThat(plan.days().get(0).activities().get(0).placeId()).isEqualTo("dl_01");
        server.verify();
    }

    @Test
    void chatWithRetryFallsBackToGeminiWhenOpenRouterFails() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String planJson = """
                {"title":"Đà Lạt Fallback","summary":"Fallback Gemini","days":[{"day":1,"theme":"Ngày 1","activities":[{"session":"MORNING","start_time":"08:00","end_time":"09:30","place_id":"dl_01","place_name":"Quảng trường Lâm Viên","estimated_cost":0,"reason":"Mở đầu"}]}],"total_estimated_cost":0,"notes":[]}
                """;
        String geminiResponse = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":"
                + new ObjectMapper().valueToTree(planJson) + "}]}}]}";

        // OpenRouter primary & fallback models both fail with 503
        server.expect(once(), requestTo(AiModelClient.OPENROUTER_CHAT_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(once(), requestTo(AiModelClient.OPENROUTER_CHAT_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        // Falls back to Gemini direct API
        server.expect(once(), requestTo(startsWith(AiModelClient.GEMINI_BASE_URL + "/models/gemini-2.5-flash:generateContent")))
                .andExpect(header("x-goog-api-key", "test-gemini-key"))
                .andRespond(withSuccess(geminiResponse, MediaType.APPLICATION_JSON));

        AiModelClient client = new AiModelClient(
                builder.build(), "test-or-key", "google/gemini-2.5-flash",
                "test-gemini-key", "gemini-2.5-flash", "", "", "", "vietmate-itinerary", 60);

        AiItineraryPlan plan = client.generateItinerary(
                "Chuyến Đà Lạt", "Lâm Đồng", 1, 2000000L, "NORMAL", sampleCandidates());

        assertThat(plan.title()).isEqualTo("Đà Lạt Fallback");
        server.verify();
    }

    @Test
    void generateItineraryHandlesOctetStreamContentTypeFromTunnelWithoutExtractionError() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String serviceResponse = """
                {"engine":"ollama","model":"vietmate-itinerary","itinerary":{"title":"Đà Nẵng 1 ngày","summary":"Tóm tắt","days":[{"day":1,"theme":"Biển","activities":[{"session":"MORNING","start_time":"08:00","end_time":"09:30","place_id":"dl_01","place_name":"Quảng trường Lâm Viên","estimated_cost":0,"reason":"Mở đầu"}]}],"total_estimated_cost":0,"notes":[]}}
                """;

        server.expect(once(), requestTo("http://localhost:8001/itineraries"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(serviceResponse, MediaType.APPLICATION_OCTET_STREAM));

        AiModelClient client = new AiModelClient(
                builder.build(), "", "gemini-2.5-flash", "http://localhost:8001", "", "", "vietmate-itinerary", 180);

        AiItineraryPlan plan = client.generateItinerary(
                "Đi Đà Nẵng", "Đà Nẵng", 1, 2000000L, "NORMAL", sampleCandidates());
        assertThat(plan.title()).isEqualTo("Đà Nẵng 1 ngày");
        server.verify();
    }

    @Test
    void generateItineraryStreamsNdjsonChunksFromOllamaAndSkipsRedundantRepairOnCosmeticCostMismatch() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        // Simulate multi-chunk NDJSON stream from Ollama (stream=true) where declared total_estimated_cost (999)
        // differs from activity sum (150000) — enrichWithCandidates fixes total automatically without a 2nd LLM call!
        String ndjsonStream = String.join("\n",
                "{\"message\":{\"role\":\"assistant\",\"content\":\"{\\\"title\\\":\\\"Đà Lạt Stream\\\",\\\"summary\\\":\\\"Nhanh\\\",\"},\"done\":false}",
                "{\"message\":{\"role\":\"assistant\",\"content\":\"\\\"days\\\":[{\\\"day\\\":1,\\\"theme\\\":\\\"Ẩm thực\\\",\\\"activities\\\":[{\\\"session\\\":\\\"AFTERNOON\\\",\\\"start_time\\\":\\\"12:00\\\",\\\"end_time\\\":\\\"13:15\\\",\"},\"done\":false}",
                "{\"message\":{\"role\":\"assistant\",\"content\":\"\\\"place_id\\\":\\\"dl_02\\\",\\\"place_name\\\":\\\"Nhà hàng Cơm Niêu\\\",\\\"estimated_cost\\\":150000,\\\"reason\\\":\\\"Ăn trưa\\\"}]}],\"},\"done\":false}",
                "{\"message\":{\"role\":\"assistant\",\"content\":\"\\\"total_estimated_cost\\\":999,\\\"notes\\\":[]}\"},\"done\":true}"
        );

        // Expect ONLY 1 HTTP call (no wasted self-repair pass!)
        server.expect(once(), requestTo("http://localhost:11434/api/chat"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(ndjsonStream, MediaType.APPLICATION_NDJSON));

        AiModelClient client = new AiModelClient(
                builder.build(), "", "gemini-2.5-flash", "", "", "http://localhost:11434", "vietmate-itinerary", 180);

        AiItineraryPlan plan = client.generateItinerary(
                "Chuyến Đà Lạt 1 ngày", "Lâm Đồng", 1, 2000000L, "NORMAL", sampleCandidates());

        assertThat(plan.title()).isEqualTo("Đà Lạt Stream");
        assertThat(plan.days()).hasSize(1);
        assertThat(plan.days().get(0).activities().get(0).placeId()).isEqualTo("dl_02");
        assertThat(plan.totalEstimatedCost()).isEqualTo(150000L);
        server.verify();
    }

    @Test
    void autoNormalizeRepairsInvertedAndOverlappingTimesInJavaWithoutSecondLlmCall() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        // Model emits inverted end_time ("10:00" -> "09:00") AND overlapping second stop ("09:15" -> "10:30")
        String quirkyJson = """
                {"title":"Đà Lạt AutoFix","summary":"Tự sửa nhanh","days":[{"day":1,"theme":"Trung tâm","activities":[{"session":"MORNING","start_time":"10:00","end_time":"09:00","place_id":"dl_01","place_name":"Quảng trường Lâm Viên","estimated_cost":0,"reason":"Điểm 1"},{"session":"MORNING","start_time":"09:15","end_time":"10:30","place_id":"dl_02","place_name":"Nhà hàng Cơm Niêu","estimated_cost":150000,"reason":"Điểm 2"}]}],"total_estimated_cost":0,"notes":[]}
                """;
        String ndjson = "{\"message\":{\"role\":\"assistant\",\"content\":"
                + new ObjectMapper().valueToTree(quirkyJson) + "},\"done\":true}";

        // Must make ONLY 1 HTTP call — autoNormalizePlan fixes time order & overlap in <1ms!
        server.expect(once(), requestTo("http://localhost:11434/api/chat"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(ndjson, MediaType.APPLICATION_NDJSON));

        AiModelClient client = new AiModelClient(
                builder.build(), "", "gemini-2.5-flash", "", "", "http://localhost:11434", "vietmate-itinerary", 65);

        AiItineraryPlan plan = client.generateItinerary(
                "Chuyến Đà Lạt", "Lâm Đồng", 1, 2000000L, "NORMAL", sampleCandidates());

        List<AiItineraryPlan.PlanActivity> acts = plan.days().get(0).activities();
        assertThat(acts).hasSize(2);
        java.time.LocalTime st0 = java.time.LocalTime.parse(acts.get(0).startTime());
        java.time.LocalTime et0 = java.time.LocalTime.parse(acts.get(0).endTime());
        java.time.LocalTime st1 = java.time.LocalTime.parse(acts.get(1).startTime());
        java.time.LocalTime et1 = java.time.LocalTime.parse(acts.get(1).endTime());
        assertThat(et0).isAfter(st0);
        assertThat(st1).isAfterOrEqualTo(et0);
        assertThat(et1).isAfter(st1);
        server.verify();
    }

    @Test
    void chatWithRetryFallsBackToOpenRouterImmediatelyWhenOllamaTimesOutOrErrors() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String planJson = """
                {"title":"Hội An Nhanh","summary":"OpenRouter fallback","days":[{"day":1,"theme":"Phố cổ","activities":[{"session":"MORNING","start_time":"10:00","end_time":"11:30","place_id":"dl_01","place_name":"Quảng trường Lâm Viên","estimated_cost":0,"reason":"Mở đầu"}]}],"total_estimated_cost":0,"notes":[]}
                """;
        String openRouterResponse = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":"
                + new ObjectMapper().valueToTree(planJson) + "}}]}";

        // Ollama tunnel returns 524 / 504 -> must fall back immediately to OpenRouter without retrying Ollama
        server.expect(once(), requestTo("http://localhost:11434/api/chat"))
                .andRespond(withStatus(HttpStatus.GATEWAY_TIMEOUT));
        server.expect(once(), requestTo(AiModelClient.OPENROUTER_CHAT_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-or-key"))
                .andRespond(withSuccess(openRouterResponse, MediaType.APPLICATION_JSON));

        AiModelClient client = new AiModelClient(
                builder.build(), "test-or-key", "google/gemini-2.5-flash-lite",
                "test-gemini-key", "gemini-2.5-flash", "", "", "http://localhost:11434", "vietmate-itinerary", 180);

        AiItineraryPlan plan = client.generateItinerary(
                "Hội An bắt đầu lúc 10h", "Lâm Đồng", 1, 2000000L, "NORMAL", sampleCandidates());

        assertThat(plan.title()).isEqualTo("Hội An Nhanh");
        assertThat(plan.days().get(0).activities().get(0).startTime()).isEqualTo("10:00");
        server.verify();
    }
}
