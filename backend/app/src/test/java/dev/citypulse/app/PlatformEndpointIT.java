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

    // ── Freshness comes only from ops.published_run (contract v1.1, Decision 6) ─

    @Test
    void getFreshness_successRunWithoutPublish_doesNotChangeFreshness() {
        // A collisions_clean run ends SUCCESS reading a newer snapshot
        // (data_as_of 2026-11-30) but publishes nothing. Freshness must still
        // reflect the PUBLISHED snapshot (2026-10-31), never the clean run.
        loadFixture("fixtures/success_no_publish_run.sql");

        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/freshness",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        // The source's "data as of" is the published snapshot, not the newer
        // unpublished one, and the unpublished run never appears anywhere here.
        assertThat(body).contains("\"dataAsOf\":\"2026-10-31\"");
        assertThat(body).doesNotContain("2026-11-30");
        assertThat(body).doesNotContain("88888888-8888-8888-8888-888888888888");
    }

    @Test
    void getFreshness_perTable_matchesPublishedRun() {
        // publishedRuns is exactly ops.published_run: the base fixture publishes
        // only the three hotspots fact tables via ops.publish().
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/freshness",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body)
                .contains("hotspots.cell_month_fact")
                .contains("hotspots.unlocated_month")
                .contains("hotspots.month_completeness")
                // The one run that published those tables.
                .contains("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    }

    @Test
    void getFreshness_tableNeverPublished_isAbsentNotError() {
        // hotspots.cluster is never published by the base fixture: it simply
        // does not appear in publishedRuns, and the endpoint still returns 200.
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/freshness",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).doesNotContain("hotspots.cluster");
    }

    @Test
    void getRuns_nonPublishingSuccessRun_stillListedInPipelineHealth() {
        // The clean run published nothing, but pipeline health lists every run.
        loadFixture("fixtures/success_no_publish_run.sql");

        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/platform/runs",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("collisions_clean");
        assertThat(body).contains("88888888-8888-8888-8888-888888888888");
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
