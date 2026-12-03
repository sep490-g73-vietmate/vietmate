package com.vietmate.ai.client;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IncrementalDayExtractorTest {

    @Test
    void extractsDaysProgressivelyAcrossArbitraryChunksAndEscapedQuotes() {
        List<IncrementalDayExtractor.ParsedDayEvent> events = new ArrayList<>();
        IncrementalDayExtractor extractor = new IncrementalDayExtractor(events::add);

        String fullJson = """
                {
                  "title": "Khám phá Đà Lạt 2N1Đ",
                  "days": [
                    {
                      "day": 1,
                      "theme": "Hồ Tuyền Lâm & \\"Săn mây\\" buổi sáng",
                      "activities": [
                        {"place_id": "DL-01", "place_name": "Hồ Tuyền Lâm", "start_time": "08:00", "end_time": "10:00", "reason": "Không khí trong lành {rất đẹp}"}
                      ]
                    },
                    {
                      "day": 2,
                      "theme": "Trung tâm Đà Lạt",
                      "activities": [
                        {"place_id": "DL-02", "place_name": "Dinh Bảo Đại", "start_time": "08:30", "end_time": "10:30", "reason": "Kiến trúc cổ"}
                      ]
                    }
                  ]
                }
                """;

        // Feed 7 chars at a time to simulate real Ollama token streaming
        for (int i = 0; i < fullJson.length(); i += 7) {
            extractor.feed(fullJson.substring(i, Math.min(fullJson.length(), i + 7)));
        }

        assertEquals(2, events.size());
        assertEquals(1, events.get(0).dayNumber());
        assertEquals("Hồ Tuyền Lâm & \"Săn mây\" buổi sáng", events.get(0).theme());
        assertEquals(1, events.get(0).activities().size());
        assertEquals("Hồ Tuyền Lâm", events.get(0).activities().get(0).get("placeName"));
        assertEquals("08:00", events.get(0).activities().get(0).get("startTime"));

        assertEquals(2, events.get(1).dayNumber());
        assertEquals("Trung tâm Đà Lạt", events.get(1).theme());
        assertEquals("Dinh Bảo Đại", events.get(1).activities().get(0).get("placeName"));
    }
}
