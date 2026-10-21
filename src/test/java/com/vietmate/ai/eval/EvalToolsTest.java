package com.vietmate.ai.eval;

import com.vietmate.ai.AiTestData;
import com.vietmate.ai.dto.ItineraryRequest;
import com.vietmate.ai.dto.Pace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EvalToolsTest {

    private static final String HEADER = "id,destination,days,startDate,groupSize,groupDescription,budget,interests,pace,localTransport,stayArea,output";

    @Test
    @DisplayName("CSV with quotes, commas and line breaks inside fields is read correctly")
    void csvQuotedFields(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("a.csv");
        Files.writeString(f, "﻿Id,Note\r\n1,\"a, \"\"b\"\"\nc\"\r\n", StandardCharsets.UTF_8);

        List<Map<String, String>> rows = CsvTable.read(f);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("id", "1").containsEntry("note", "a, \"b\"\nc");
    }

    @Test
    @DisplayName("Semicolon CSV (Excel, Vietnamese locale) is detected")
    void semicolonCsv(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("b.csv");
        Files.writeString(f, "id;budget\nTC1;4.000.000\n", StandardCharsets.UTF_8);

        assertThat(CsvTable.read(f).get(0)).containsEntry("budget", "4.000.000");
    }

    @Test
    @DisplayName("A test-case row becomes an ItineraryRequest")
    void testCaseRow() {
        ItineraryRequest r = TestCaseMapper.toRequest(Map.of("id", "TC1", "destination", "Đà Lạt", "days", "2",
                "startdate", "24/10/2026", "groupsize", "4", "budget", "4.000.000đ", "interests", "thiên nhiên; ẩm thực",
                "pace", "chậm"));

        assertThat(r.startDate()).isEqualTo(LocalDate.of(2026, 10, 24));
        assertThat(r.budget()).isEqualTo(4_000_000);
        assertThat(r.interests()).containsExactly("thiên nhiên", "ẩm thực");
        assertThat(r.pace()).isEqualTo(Pace.SLOW);
    }

    @Test
    @DisplayName("Exporter writes one JSONL line per valid sample and skips invalid ones")
    void exporter(@TempDir Path dir) throws Exception {
        String good = AiTestData.GOOD_JSON.replace("\"", "\"\"").replace("\n", " ");
        StringBuilder csv = new StringBuilder(HEADER).append("\n");
        for (int i = 1; i <= 10; i++) {
            csv.append("S").append(i).append(",Đà Lạt,1,2026-10-24,4,gia đình,2000000,thiên nhiên,chậm,taxi,trung tâm,\"")
                    .append(good).append("\"\n");
        }
        csv.append("BAD,Đà Lạt,1,2026-10-24,4,,2000000,thiên nhiên,chậm,,,\"không phải JSON\"\n");
        Path f = dir.resolve("samples.csv");
        Files.writeString(f, csv.toString(), StandardCharsets.UTF_8);

        TrainingDataExporter.Result r = TrainingDataExporter.export(f, dir.resolve("out"));

        assertThat(r.train()).isEqualTo(9);
        assertThat(r.validation()).isEqualTo(1);
        assertThat(r.skipped()).singleElement().asString().startsWith("BAD:");
        String line = Files.readAllLines(dir.resolve("out/train.jsonl"), StandardCharsets.UTF_8).get(0);
        assertThat(line).startsWith("{").contains("\"systemInstruction\"").contains("\"role\":\"model\"")
                .contains("Điểm đến: Đà Lạt").doesNotContain("\n");
    }
}
