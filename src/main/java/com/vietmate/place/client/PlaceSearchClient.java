package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceDetail;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Places API (New) for the place pages (API-02 Text Search, API-03 Place Details, UC031, SCR-14).
 * {@link PlacesClient} keeps the one-result lookup used by the feasibility check.
 */
@Component
public class PlaceSearchClient {

    static final String SEARCH_URL = "https://places.googleapis.com/v1/places:searchText";
    static final String DETAILS_URL = "https://places.googleapis.com/v1/places/{id}?languageCode=vi&regionCode=VN";
    static final String SEARCH_FIELDS = "places.id,places.displayName,places.formattedAddress,places.location,"
            + "places.rating,places.userRatingCount,places.primaryTypeDisplayName,places.businessStatus,"
            + "places.currentOpeningHours.openNow";
    static final String DETAIL_FIELDS = "id,displayName,formattedAddress,location,rating,userRatingCount,"
            + "primaryTypeDisplayName,businessStatus,currentOpeningHours.openNow,regularOpeningHours.weekdayDescriptions,"
            + "nationalPhoneNumber,websiteUri,googleMapsUri,priceLevel,editorialSummary";
    static final int MAX_RESULTS = 10;
    private static final double NEAR_RADIUS_METERS = 20_000;

    private final RestClient restClient;
    private final MapsProperties properties;

    public PlaceSearchClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Text search with the filters of the form (API-02).
     *
     * @throws MapsApiException when the key is missing or Google returns an error (bad key, quota, network)
     */
    public List<PlaceSummary> search(PlaceSearchForm form) {
        requireKey();
        Map<String, Object> body = new HashMap<>();
        body.put("textQuery", form.q());
        body.put("languageCode", "vi");
        body.put("regionCode", "VN");
        body.put("pageSize", MAX_RESULTS);
        if (form.type() != null) {
            body.put("includedType", form.type());
            body.put("strictTypeFiltering", true);
        }
        if (form.minRating() != null && form.minRating() > 0) {
            body.put("minRating", form.minRating());
        }
        if (form.onlyOpen()) {
            body.put("openNow", true);
        }
        LatLng near = form.near();
        if (near != null) {
            body.put("locationBias", Map.of("circle", Map.of(
                    "center", Map.of("latitude", near.latitude(), "longitude", near.longitude()),
                    "radius", NEAR_RADIUS_METERS)));
        }
        SearchResponse response;
        try {
            response = restClient.post().uri(SEARCH_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Goog-Api-Key", properties.apiKey())
                    .header("X-Goog-FieldMask", SEARCH_FIELDS)
                    .body(body)
                    .retrieve()
                    .body(SearchResponse.class);
        } catch (RestClientException e) {
            throw new MapsApiException("Places search failed: " + e.getMessage(), e);
        }
        if (response == null || response.places() == null) {
            return List.of();
        }
        return response.places().stream().map(PlaceSearchClient::toSummary).toList();
    }

    /**
     * Details of one place (API-03).
     *
     * @return empty when Google does not know this place id
     * @throws MapsApiException when the key is missing or Google returns another error
     */
    public Optional<PlaceDetail> details(String placeId) {
        requireKey();
        Place p;
        try {
            p = restClient.get().uri(DETAILS_URL, placeId)
                    .header("X-Goog-Api-Key", properties.apiKey())
                    .header("X-Goog-FieldMask", DETAIL_FIELDS)
                    .retrieve()
                    .body(Place.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND
                    || (e.getStatusCode() == HttpStatus.BAD_REQUEST && e.getResponseBodyAsString().contains("Not a valid"))) {
                return Optional.empty();
            }
            throw new MapsApiException("Place details failed: " + e.getMessage(), e);
        } catch (RestClientException e) {
            throw new MapsApiException("Place details failed: " + e.getMessage(), e);
        }
        if (p == null || p.id() == null) {
            return Optional.empty();
        }
        return Optional.of(new PlaceDetail(p.id(), text(p.displayName()), p.formattedAddress(), location(p),
                p.rating(), p.userRatingCount(), text(p.primaryTypeDisplayName()), openNow(p), p.businessStatus(),
                p.nationalPhoneNumber(), p.websiteUri(), p.googleMapsUri(), p.priceLevel(), text(p.editorialSummary()),
                p.regularOpeningHours() == null ? List.of() : p.regularOpeningHours().weekdayDescriptions()));
    }

    private void requireKey() {
        if (!properties.configured()) {
            throw new MapsApiException("GOOGLE_MAPS_API_KEY is not set");
        }
    }

    static PlaceSummary toSummary(Place p) {
        return new PlaceSummary(p.id(), text(p.displayName()), p.formattedAddress(), location(p),
                p.rating(), p.userRatingCount(), text(p.primaryTypeDisplayName()), openNow(p), p.businessStatus());
    }

    private static String text(LocalizedText t) {
        return t == null ? null : t.text();
    }

    private static LatLng location(Place p) {
        return p.location() == null ? null : new LatLng(p.location().latitude(), p.location().longitude());
    }

    private static Boolean openNow(Place p) {
        return p.currentOpeningHours() == null ? null : p.currentOpeningHours().openNow();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchResponse(List<Place> places) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Place(String id, LocalizedText displayName, String formattedAddress, Location location,
                 Double rating, Integer userRatingCount, LocalizedText primaryTypeDisplayName, String businessStatus,
                 CurrentHours currentOpeningHours, RegularHours regularOpeningHours,
                 String nationalPhoneNumber, String websiteUri, String googleMapsUri, String priceLevel,
                 LocalizedText editorialSummary) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record LocalizedText(String text) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Location(double latitude, double longitude) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CurrentHours(Boolean openNow) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RegularHours(List<String> weekdayDescriptions) { }
}
