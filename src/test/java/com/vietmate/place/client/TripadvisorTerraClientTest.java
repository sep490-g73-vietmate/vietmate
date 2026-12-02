package com.vietmate.place.client;

import com.vietmate.place.dto.PlaceInfo;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TripadvisorTerraClientTest {

    @Test
    void lookupBestMatchParsesStatusOpeningHoursRatingAndCachesFor24Hours() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String searchJson = """
                {
                  "data": [
                    {
                      "location": {
                        "id": 8088661,
                        "names": [{"language": "en", "value": "Bun Cha Huong Lien", "primary": true}],
                        "addresses": [{"formatted": "24 Le Van Huu, Hanoi Vietnam"}],
                        "coordinates": {"latitude": 21.018072, "longitude": 105.853882},
                        "overall_rating": {"rating": 4.1, "count": 1003}
                      }
                    }
                  ]
                }
                """;
        String detailJson = """
                {
                  "id": 8088661,
                  "names": [{"language": "en", "value": "Bun Cha Huong Lien", "primary": true}],
                  "status": {"value": "OPEN"},
                  "addresses": [{"formatted": "24 Le Van Huu, Hanoi Vietnam"}],
                  "coordinates": {"latitude": 21.018072, "longitude": 105.853882},
                  "overall_rating": {"rating": 4.1, "count": 1003},
                  "price_level": "$$",
                  "opening_hours": {
                    "periods": [
                      {"day_of_week": "Monday", "opens": "08:00", "closes": "20:30"},
                      {"day_of_week": "Sunday", "opens": "08:00", "closes": "20:30"}
                    ]
                  }
                }
                """;

        server.expect(requestTo(containsString("/api/catalog/locations/search")))
                .andExpect(header("X-API-Key", "test-terra-key"))
                .andRespond(withSuccess(searchJson, MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/api/locations/8088661?version=1")))
                .andExpect(header("X-API-Key", "test-terra-key"))
                .andRespond(withSuccess(detailJson, MediaType.APPLICATION_JSON));

        TripadvisorTerraClient client = new TripadvisorTerraClient(
                builder.build(), "test-terra-key", "https://terra.tripadvisor.com", true);

        Optional<TripadvisorTerraClient.TerraPlaceDetail> first = client.lookupBestMatch("Bun Cha Huong Lien", "Hanoi");
        assertTrue(first.isPresent());
        TripadvisorTerraClient.TerraPlaceDetail d = first.get();
        assertEquals(8088661L, d.locationId());
        assertEquals("OPERATIONAL", d.businessStatus());
        assertEquals(4.1, d.rating());
        assertEquals(1003, d.reviewCount());
        assertEquals("$$", d.priceLevel());
        assertEquals(2, d.openingPeriods().size());

        PlaceInfo info = d.toPlaceInfo();
        assertFalse(info.closed());
        assertTrue(info.isOpen(DayOfWeek.MONDAY, LocalTime.of(12, 0), LocalTime.of(13, 0)));
        assertFalse(info.isOpen(DayOfWeek.MONDAY, LocalTime.of(21, 0), LocalTime.of(22, 0)));
        assertNotNull(info.location());

        // Second identical lookup must hit 24h cache without calling HTTP server again
        Optional<TripadvisorTerraClient.TerraPlaceDetail> second = client.lookupBestMatch("Bun Cha Huong Lien", "Hanoi");
        assertTrue(second.isPresent());
        server.verify();
    }
}
