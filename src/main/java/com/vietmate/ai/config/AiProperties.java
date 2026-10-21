package com.vietmate.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Gemini on Vertex AI (API-01, SDD IV.1). Values come from .env.
 *
 * @param projectId      Google Cloud project id (GCP_PROJECT_ID)
 * @param region         Vertex AI region, e.g. us-central1 (GCP_REGION)
 * @param model          base model name, or the full endpoint name of the fine-tuned model
 *                       "projects/{id}/locations/{region}/endpoints/{endpointId}" (GEMINI_MODEL)
 * @param temperature    sampling temperature; low values give more stable itineraries
 * @param timeoutSeconds read timeout of one Gemini call (SDD IV.1: 60 s)
 * @param maxRetries     extra attempts after a timeout, 429 or 5xx (SDD IV.1: 2)
 */
@ConfigurationProperties("vietmate.ai")
public record AiProperties(String projectId, String region, String model, Double temperature,
                           Integer timeoutSeconds, Integer maxRetries) {

    public AiProperties {
        if (region == null || region.isBlank()) {
            region = "us-central1";
        }
        if (temperature == null) {
            temperature = 0.4;
        }
        if (timeoutSeconds == null || timeoutSeconds <= 0) {
            timeoutSeconds = 60;
        }
        if (maxRetries == null || maxRetries < 0) {
            maxRetries = 2;
        }
    }

    public boolean configured() {
        return projectId != null && !projectId.isBlank() && model != null && !model.isBlank();
    }

    /** True when {@link #model} points to a fine-tuned model endpoint instead of a base model. */
    public boolean tunedEndpoint() {
        return model != null && model.startsWith("projects/");
    }

    /** generateContent URL for the configured model. */
    public String generateContentUrl() {
        String host = "https://" + region + "-aiplatform.googleapis.com/v1/";
        String resource = tunedEndpoint()
                ? model
                : "projects/" + projectId + "/locations/" + region + "/publishers/google/models/" + model;
        return host + resource + ":generateContent";
    }
}
