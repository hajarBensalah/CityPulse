package dev.citypulse.app;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformEndpointIT extends BaseIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/hotspots_sample.sql");
    }

    // ── GET /api/v1/platform/runs ────────────────────────────────────────────

    @Test
    void getRuns_happyPath_returnsPublishedRun() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/runs",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"job\":\"collisions\"");
        assertThat(body).contains("\"status\":\"SUCCESS\"");
    }

    @Test
    void getRuns_jobFilter_returnsMatchingRuns() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/runs?job=collisions",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("collisions");
    }

    @Test
    void getRuns_jobFilter_unknownJob_returnsEmptyList() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/runs?job=nonexistent_job",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo("[]");
    }

    @Test
    void getRuns_limitParam_isRespected() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/runs?limit=1",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        // The fixture has 2 runs; limit=1 should return exactly 1
        String body = response.getBody();
        assertThat(body).isNotNull();
        // Count occurrences of "runId" to verify limit
        int count = countOccurrences(body, "\"job\"");
        assertThat(count).isEqualTo(1);
    }

    // ── GET /api/v1/platform/freshness ───────────────────────────────────────

    @Test
    void getFreshness_happyPath_containsSourceAndPublishedRuns() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/freshness",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"sources\"");
        assertThat(body).contains("\"publishedRuns\"");
        assertThat(body).contains("nyc-collisions-h9gi");
        assertThat(body).contains("hotspots.cell_month_fact");
    }

    @Test
    void getFreshness_freshnessStatusIsPresent() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/freshness",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        // Status should be one of OK, STALE, UNKNOWN
        assertThat(body).containsAnyOf("\"status\":\"OK\"", "\"status\":\"STALE\"", "\"status\":\"UNKNOWN\"");
    }

    @Test
    void getFreshness_gridBlock_present_withLineage() {
        // Publish ref.nta / ref.h3_cell (reference_geo run) on top of the base fixture.
        loadFixture("fixtures/grid_lineage_sample.sql");

        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/freshness",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body)
                .contains("\"grid\"")
                .contains("ref.nta")
                .contains("ref.h3_cell")
                .contains("\"gridVersion\":\"h3-4.1.1/nyc-bbox-v1\"")
                .contains("\"h3Resolution\":9");
    }

    @Test
    void getFreshness_gridBlock_emptyWhenNoRefPublished() {
        // Base fixture publishes only hotspots tables, so no ref grid lineage.
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/freshness",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"grid\":[]");
    }

    // ── Actuator ─────────────────────────────────────────────────────────────

    @Test
    void actuatorHealth_isUp() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/actuator/health",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static int countOccurrences(String text, String substring) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(substring, idx)) != -1) {
            count++;
            idx += substring.length();
        }
        return count;
    }
}
