package com.vietmate.ai.client;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * Reads Google Application Default Credentials: on a developer machine they come from
 * "gcloud auth application-default login"; on a server from a service account
 * (GOOGLE_APPLICATION_CREDENTIALS). Loaded lazily, so the application starts without them.
 */
@Component
public class GoogleAccessTokenProvider implements AccessTokenProvider {

    private static final String SCOPE = "https://www.googleapis.com/auth/cloud-platform";

    private GoogleCredentials credentials;

    @Override
    public synchronized String accessToken() {
        try {
            if (credentials == null) {
                credentials = GoogleCredentials.getApplicationDefault().createScoped(List.of(SCOPE));
            }
            credentials.refreshIfExpired();
            AccessToken token = credentials.getAccessToken();
            if (token == null) {
                credentials.refresh();
                token = credentials.getAccessToken();
            }
            return token.getTokenValue();
        } catch (IOException e) {
            throw new AiClientException("No Google credentials: run \"gcloud auth application-default login\"", e, false);
        }
    }
}
