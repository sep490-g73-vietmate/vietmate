package com.vietmate.ai.service.impl;

import com.vietmate.ai.client.GeminiClient;
import com.vietmate.ai.client.GeminiClient.Message;
import com.vietmate.ai.dto.AiItineraryResult;
import com.vietmate.ai.dto.FeasibilityReport;
import com.vietmate.ai.dto.ItineraryDraft;
import com.vietmate.ai.dto.ItineraryRequest;
import com.vietmate.ai.service.AiItineraryService;
import com.vietmate.ai.service.FeasibilityChecker;
import com.vietmate.ai.service.InvalidAiOutputException;
import com.vietmate.ai.service.ItineraryDraftParser;
import com.vietmate.ai.service.PromptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Flow: build the prompt → Gemini → parse. If the answer is not a valid itinerary, Gemini gets
 * one correction message listing the problems; then the feasibility check runs on the draft.
 */
@Service
public class AiItineraryServiceImpl implements AiItineraryService {

    private static final Logger log = LoggerFactory.getLogger(AiItineraryServiceImpl.class);

    private final GeminiClient gemini;
    private final PromptService prompts;
    private final ItineraryDraftParser parser;
    private final FeasibilityChecker checker;

    public AiItineraryServiceImpl(GeminiClient gemini, PromptService prompts, ItineraryDraftParser parser,
                                  FeasibilityChecker checker) {
        this.gemini = gemini;
        this.prompts = prompts;
        this.parser = parser;
        this.checker = checker;
    }

    @Override
    public AiItineraryResult generate(ItineraryRequest request) {
        String system = prompts.systemInstruction();
        String user = prompts.userText(request);

        String raw = gemini.generate(system, List.of(Message.user(user)));
        int attempts = 1;
        ItineraryDraft draft;
        try {
            draft = parser.parse(raw, request.days());
        } catch (InvalidAiOutputException first) {
            log.info("Gemini answer rejected, asking for a correction: {}", first.getMessage());
            attempts = 2;
            raw = gemini.generate(system, List.of(
                    Message.user(user), Message.model(raw), Message.user(prompts.correctionText(first.getMessage()))));
            draft = parser.parse(raw, request.days());
        }
        FeasibilityReport report = checker.check(request, draft);
        return new AiItineraryResult(draft, report, raw, attempts);
    }
}
