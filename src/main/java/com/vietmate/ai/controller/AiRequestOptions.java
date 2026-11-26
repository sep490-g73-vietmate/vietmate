package com.vietmate.ai.controller;

import com.vietmate.ai.dto.AiRequestOption;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The suggested requests of the AI form (UC041), called from the template as {@code ${@aiRequestOptions.groups()}}
 * so every controller that renders the form gets them. Coded by Bắc (Weekly W12-6.10).
 */
@Component("aiRequestOptions")
public class AiRequestOptions {

    public Map<String, List<AiRequestOption>> groups() {
        return AiRequestOption.grouped();
    }

    /** Hours for the first-day start / last-day end selects. */
    public List<Integer> hours() {
        return IntStream.rangeClosed(AiRequestOption.MIN_HOUR, AiRequestOption.MAX_HOUR).boxed().toList();
    }
}
