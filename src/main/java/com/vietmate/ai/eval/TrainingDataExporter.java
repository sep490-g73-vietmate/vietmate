package com.vietmate.ai.eval;

import com.vietmate.ai.dto.ItineraryRequest;
import com.vietmate.ai.service.InvalidAiOutputException;
import com.vietmate.ai.service.ItineraryDraftParser;
import com.vietmate.ai.service.PromptService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Converts the training sheet (saved from Excel as "CSV UTF-8") into the JSONL files used by
 * Vertex AI supervised fine-tuning. Every line gets the same system instruction and the same
 * eight-line user text as the application sends (PromptService), so training and use match.
 * <p>Sheet columns: id, destination, days, startDate, groupSize, groupDescription, budget, interests,
 * pace, localTransport, stayArea, output (the checked itinerary JSON). Rows whose output is not a valid
 * itinerary are skipped and listed. Every 10th valid row goes to validation.jsonl.</p>
 * <pre>
 * .\mvnw.cmd -q compile spring-boot:run "-Dspring-boot.run.main-class=com.vietmate.ai.eval.TrainingDataExporter" "-Dspring-boot.run.arguments=ai-train/samples.csv ai-train"
 * </pre>
 */
public final class TrainingDataExporter {

    private static final int VALIDATION_EVERY = 10;

    private TrainingDataExporter() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 1) {
            System.err.println("Usage: TrainingDataExporter <samples.csv> [outputDir]");
            System.exit(1);
        }
        Result r = export(Path.of(args[0]), Path.of(args.length > 1 ? args[1] : "ai-train"));
        System.out.println("train.jsonl: " + r.train() + " lines, validation.jsonl: " + r.validation() + " lines");
        r.skipped().forEach(s -> System.out.println("SKIPPED " + s));
    }

    public record Result(int train, int validation, List<String> skipped) { }

    public static Result export(Path csv, Path outDir) throws IOException {
        PromptService prompts = new PromptService();
        ItineraryDraftParser parser = new ItineraryDraftParser();
        JsonMapper mapper = JsonMapper.builder().build();
        String system = prompts.systemInstruction();

        List<String> train = new ArrayList<>();
        List<String> validation = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        int valid = 0;
        for (Map<String, String> row : CsvTable.read(csv)) {
            String id = row.getOrDefault("id", "?");
            try {
                ItineraryRequest request = TestCaseMapper.toRequest(row);
                String output = row.getOrDefault("output", "");
                parser.parse(output, request.days());
                String compact = mapper.writeValueAsString(mapper.readTree(ItineraryDraftParser.extractJson(output)));
                String line = mapper.writeValueAsString(Map.of(
                        "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                        "contents", List.of(
                                Map.of("role", "user", "parts", List.of(Map.of("text", prompts.userText(request)))),
                                Map.of("role", "model", "parts", List.of(Map.of("text", compact))))));
                valid++;
                (valid % VALIDATION_EVERY == 0 ? validation : train).add(line);
            } catch (InvalidAiOutputException | IllegalArgumentException | JacksonException e) {
                skipped.add(id + ": " + e.getMessage());
            }
        }
        Files.createDirectories(outDir);
        Files.write(outDir.resolve("train.jsonl"), train, StandardCharsets.UTF_8);
        Files.write(outDir.resolve("validation.jsonl"), validation, StandardCharsets.UTF_8);
        return new Result(train.size(), validation.size(), skipped);
    }
}
