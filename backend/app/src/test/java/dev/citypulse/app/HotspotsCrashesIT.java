package dev.citypulse.app;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/** GET /api/v1/hotspots/cells/{id}/crashes and /summary (contract v1.3). */
class HotspotsCrashesIT extends BaseIntegrationTest {

    private static final String CELL = "892a100d67bffff";      // has 6 crashes
    private static final String EMPTY_CELL = "892a100d673ffff"; // exists, no crashes
    private static final String UNKNOWN_CELL = "0123456789abcde"; // valid format, not in ref

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/hotspots_crashes_sample.sql");
    }

    private ResponseEntity<String> get(String path) {
        return restTemplate.getForEntity(baseUrl() + path, String.class);
    }

    // ── /crashes ────────────────────────────────────────────────────────────

    @Test
    void crashes_happyPath_returnsGeoJsonPointsNewestFirst() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/" + CELL + "/crashes");

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getHeaders().getContentType())
                .satisfies(ct -> assertThat(ct.isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue());
        String body = r.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"type\":\"FeatureCollection\"");
        assertThat(body).contains("\"total\":6").contains("\"returned\":6");
        assertThat(body).contains("\"Point\"");
        assertThat(body).contains("\"provenance\"").contains("\"dataAsOf\":\"2026-10-31\"");
        assertThat(body).contains("\"crashTime\":\"18:45:00\"");
        // Newest first: 2026-10-20 (4400004) before 2026-09-05 (4400005).
        assertThat(body.indexOf("4400004")).isLessThan(body.indexOf("4400005"));
    }

    @Test
    void crashes_unpublishedRowIsHidden() {
        String body = get("/api/v1/hotspots/cells/" + CELL + "/crashes").getBody();
        assertThat(body).isNotNull();
        assertThat(body).doesNotContain("9999999").doesNotContain("UNPUBLISHED STREET");
    }

    @Test
    void crashes_severityFilter_returnsOnlyThatSeverity() {
        String body = get("/api/v1/hotspots/cells/" + CELL + "/crashes?severity=injury").getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"total\":3");
        assertThat(body).contains("\"severity\":\"injury\"");
        assertThat(body).doesNotContain("\"severity\":\"fatal\"").doesNotContain("\"severity\":\"no_injury\"");
    }

    @Test
    void crashes_dateRangeFilter_narrowsToOctober() {
        String body = get("/api/v1/hotspots/cells/" + CELL
                + "/crashes?from=2026-10-01&to=2026-10-31").getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"total\":4");
        assertThat(body).doesNotContain("4400005").doesNotContain("4400006"); // September crashes
    }

    @Test
    void crashes_limitCapsThePageButNotTheTotal() {
        String body = get("/api/v1/hotspots/cells/" + CELL + "/crashes?limit=2").getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"total\":6").contains("\"returned\":2").contains("\"limit\":2");
    }

    @Test
    void crashes_emptyCell_returns200WithZeroTotal() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/" + EMPTY_CELL + "/crashes");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).isNotNull();
        assertThat(r.getBody()).contains("\"total\":0").contains("\"features\":[]");
    }

    @Test
    void crashes_unknownCell_returns404() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/" + UNKNOWN_CELL + "/crashes");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody()).contains("\"title\":\"Cell Not Found\"");
    }

    @Test
    void crashes_malformedCell_returns400() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/NOTACELL/crashes");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody()).contains("\"title\":\"Invalid Cell ID\"");
    }

    @Test
    void crashes_badSeverity_returns400() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/" + CELL + "/crashes?severity=broken");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody()).contains("\"status\":400").contains("Unknown severity");
    }

    @Test
    void crashes_limitOverMax_returns400() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/" + CELL + "/crashes?limit=9999");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody()).contains("\"status\":400").contains("between 1 and 2000");
    }

    // ── /summary ──────────────────────────────────────────────────────────────

    @Test
    void summary_happyPath_aggregatesAndCarriesGistar() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/" + CELL
                + "/summary?window=2026&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"ntaName\":\"Williamsburg\"").contains("\"borough\":\"BROOKLYN\"");
        assertThat(body).contains("\"totalCrashes\":6");
        assertThat(body).contains("\"severity\":{\"fatal\":1,\"injury\":3,\"noInjury\":2}");
        assertThat(body).contains(
                "\"victims\":{\"killed\":1,\"injured\":4,\"pedInjured\":1,\"cycInjured\":1,\"motoInjured\":2}");
        assertThat(body).contains("\"label\":\"Driver Inattention/Distraction\",\"count\":3");
        assertThat(body).contains("\"label\":\"ATLANTIC AVENUE\",\"count\":4");
        // Gi* standing for 2026 / n_fatal: cell ranks #1, hotspot.
        assertThat(body).contains("\"hasData\":true").contains("\"hotspot\":true").contains("\"rank\":1");
        assertThat(body).contains("\"rangeResolved\":true")
                .contains("\"from\":\"2026-01-01\"").contains("\"to\":\"2026-12-01\"");
    }

    @Test
    void summary_emptyCell_zeroTotalsAndNoGistarData() {
        String body = get("/api/v1/hotspots/cells/" + EMPTY_CELL
                + "/summary?window=2026&variable=n_fatal").getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"totalCrashes\":0");
        assertThat(body).contains("\"hasData\":false");
    }

    @Test
    void summary_unknownCell_returns404() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/" + UNKNOWN_CELL
                + "/summary?window=2026&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody()).contains("\"title\":\"Cell Not Found\"");
    }

    @Test
    void summary_badWindow_returns400() {
        ResponseEntity<String> r = get("/api/v1/hotspots/cells/" + CELL + "/summary?window=nope");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody()).contains("\"status\":400");
    }
}
