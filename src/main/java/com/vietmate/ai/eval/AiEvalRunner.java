package com.vietmate.ai.eval;

import com.vietmate.ai.config.AiProperties;
import com.vietmate.ai.dto.AiItineraryResult;
import com.vietmate.ai.dto.FeasibilityIssue;
import com.vietmate.ai.dto.ItineraryRequest;
import com.vietmate.ai.service.AiItineraryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Runs the AI test cases (Report 5.4.1) against the model in GEMINI_MODEL and writes the answers
 * and the automatic feasibility check to CSV, so the team can score them by hand. Run it once with
 * the base model and once with the fine-tuned model:
 * <pre>
 * .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=ai-eval" "-Dspring-boot.run.arguments=--vietmate.ai.eval.input=ai-eval/test-cases.csv"
 * </pre>
 * Output: ai-eval/&lt;yyyyMMdd-HHmm&gt;/results.csv and one raw JSON file per test case.
 */
@Component
@Profile("ai-eval")
public class AiEvalRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AiEvalRunner.class);

    static final List<String> HEADER = List.of("id", "model", "status", "attempts", "seconds", "feasibility_score",
            "errors", "warnings", "real_data", "issues", "raw_file");

    private final AiItineraryService service;
    private final AiProperties properties;
    private final String input;
    private final String outputRoot;

    public AiEvalRunner(AiItineraryService service, AiProperties properties,
                        @Value("${vietmate.ai.eval.input:ai-eval/test-cases.csv}") String input,
                        @Value("${vietmate.ai.eval.output:ai-eval}") String outputRoot) {
        this.service = service;
        this.properties = properties;
        this.input = input;
        this.outputRoot = outputRoot;
    }

    @Override
    public void run(String... args) throws Exception {
        List<Map<String, String>> cases = CsvTable.read(Path.of(input));
        Path out = Path.of(outputRoot, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")));
        Files.createDirectories(out.resolve("raw"));
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, String> row : cases) {
            String id = row.getOrDefault("id", "case" + (rows.size() + 1)).trim();
            rows.add(runOne(id, row, out));
            CsvTable.write(out.resolve("results.csv"), HEADER, rows); // keep partial results if the run stops
        }
        log.info("AI evaluation finished: {} test cases, results in {}", rows.size(), out.toAbsolutePath());
    }

    List<String> runOne(String id, Map<String, String> row, Path out) {
        long started = System.nanoTime();
        try {
            ItineraryRequest request = TestCaseMapper.toRequest(row);
            AiItineraryResult result = service.generate(request);
            Path raw = out.resolve("raw").resolve(id + ".json");
            Files.writeString(raw, result.rawJson(), StandardCharsets.UTF_8);
            String issues = result.report().issues().stream()
                    .map(i -> i.severity() + " " + i.type() + ": " + i.message())
                    .collect(Collectors.joining("\n"));
            return List.of(id, properties.model(), "OK", String.valueOf(result.attempts()), seconds(started),
                    String.valueOf(result.report().score()), String.valueOf(result.report().errors()),
                    String.valueOf(result.report().warnings() - skipped(result)), String.valueOf(result.report().realDataUsed()),
                    issues, "raw/" + id + ".json");
        } catch (Exception e) {
            log.warn("Test case {} failed: {}", id, e.getMessage());
            return List.of(id, properties.model(), "FAILED", "", seconds(started), "0", "", "", "", e.getMessage(), "");
        }
    }

    private static long skipped(AiItineraryResult r) {
        return r.report().issues().stream().filter(i -> i.type() == FeasibilityIssue.Type.CHECK_SKIPPED).count();
    }

    private static String seconds(long startedNanos) {
        return String.format("%.1f", (System.nanoTime() - startedNanos) / 1e9);
    }
}
