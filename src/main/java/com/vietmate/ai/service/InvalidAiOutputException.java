package com.vietmate.ai.service;

import java.util.List;

/** Gemini answered, but the answer is not a usable itinerary (bad JSON, missing fields, wrong days). */
public class InvalidAiOutputException extends RuntimeException {

    private final List<String> problems;

    public InvalidAiOutputException(List<String> problems) {
        super(String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
