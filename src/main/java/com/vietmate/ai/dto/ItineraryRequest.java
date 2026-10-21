package com.vietmate.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * What the traveller asks for when creating an itinerary with AI. The same eight lines are used
 * in the training samples, so the prompt is always built from this record (see PromptService).
 *
 * @param groupDescription who travels, e.g. "2 người lớn, 2 trẻ em 6 và 9 tuổi"
 * @param budget           total budget of the group in VND, travel to the destination excluded
 * @param localTransport   e.g. "taxi / xe công nghệ", "xe máy thuê"
 * @param stayArea         where the group sleeps, e.g. "khu trung tâm (gần chợ Đà Lạt)"
 */
public record ItineraryRequest(
        @NotBlank @Size(max = 100) String destination,
        @Min(1) @Max(7) int days,
        @NotNull LocalDate startDate,
        @Min(1) @Max(30) int groupSize,
        @Size(max = 200) String groupDescription,
        @Min(0) long budget,
        @NotNull @Size(min = 1, max = 10) List<@NotBlank String> interests,
        @NotNull Pace pace,
        @Size(max = 100) String localTransport,
        @Size(max = 200) String stayArea) {

    public ItineraryRequest {
        interests = interests == null ? List.of() : List.copyOf(interests);
    }
}
