package dev.citypulse.app;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotsAnalyticsIT extends BaseIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/hotspots_gistar_sample.sql");
    }

    private ResponseEntity<String> get(String path) {
        return restTemplate.getForEntity(baseUrl() + path, String.class);
    }

    // ── GET /api/v1/hotspots/gistar ─────────────────────────────────────────

    @Test
    void gistar_happyPath_rankedAndCorrected() {
        ResponseEntity<String> r = get("/api/v1/hotspots/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        assertThat(body)
                .contains("\"window\":\"last36m\"")
                .contains("\"variable\":\"n_fatal\"")
                .contains("\"totalTests\":4")
                .contains("\"alpha\":0.05")
                // top cell is the highest z-score, rank 1, significant
                .contains("\"cellId\":\"892a100d67bffff\"")
                .contains("\"rank\":1")
                .contains("\"significant\":true")
                .contains("\"significant\":false")
                .contains("\"provenance\"");
    }

    @Test
    void gistar_unpublishedSentinelNeverReturned() {
        ResponseEntity<String> r = get("/api/v1/hotspots/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).doesNotContain("999");
    }

    @Test
    void gistar_boroughFilter_keepsTotalTests() {
        ResponseEntity<String> r = get("/api/v1/hotspots/gistar?window=last36m&variable=n_fatal&borough=BROOKLYN");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        assertThat(body).contains("\"totalTests\":4");          // family size unchanged
        assertThat(body).contains("BROOKLYN").doesNotContain("MANHATTAN");
    }

    @Test
    void gistar_windowFilter_isolatesFamily() {
        ResponseEntity<String> r = get("/api/v1/hotspots/gistar?window=2024&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("\"totalTests\":1");
    }

    @Test
    void gistar_limitRespected() {
        ResponseEntity<String> r = get("/api/v1/hotspots/gistar?window=last36m&variable=n_fatal&limit=1");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        // exactly one cell entry (one "rank" occurrence)
        assertThat(countOccurrences(r.getBody(), "\"rank\"")).isEqualTo(1);
    }

    @Test
    void gistar_badWindow_returns400() {
        assertThat(get("/api/v1/hotspots/gistar?window=1999&variable=n_fatal").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void gistar_badVariable_returns400() {
        assertThat(get("/api/v1/hotspots/gistar?window=last36m&variable=n_bogus").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // ── GET /api/v1/hotspots/cells/{cellId}/gistar ──────────────────────────

    @Test
    void cellGistar_scoredCell_returnsStatsRankAndHotspot() {
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/cells/892a100d67bffff/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"hasData\":true")
                .contains("\"cellId\":\"892a100d67bffff\"")
                .contains("\"totalTests\":4")
                .contains("\"rank\":1")
                .contains("\"significant\":true")
                .contains("\"hotspot\":true")
                .contains("\"provenance\"");
    }

    @Test
    void cellGistar_knownCellOutsideUniverse_returns200WithNoData() {
        // Harbor cell exists in ref.h3_cell but has no cell_gistar row.
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/cells/892a1072800ffff/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"hasData\":false")
                .contains("\"zScore\":null")
                .contains("\"significant\":null")
                .contains("\"hotspot\":null");
    }

    @Test
    void cellGistar_unknownCell_returns404() {
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/cells/892afffffffffff/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void cellGistar_badCellIdFormat_returns400() {
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/cells/NOTACELL/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // ── Caching keyed by published run_id ────────────────────────────────────

    @Test
    void gistar_republish_invalidatesCache() {
        // First read warms the cache under the original published run_id.
        ResponseEntity<String> first = get("/api/v1/hotspots/gistar?window=last36m&variable=n_fatal");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getBody()).doesNotContain("9.9");

        // A new publish rewrites ops.published_run.run_id (the cache key).
        loadFixture("fixtures/hotspots_gistar_republish.sql");

        ResponseEntity<String> second = get("/api/v1/hotspots/gistar?window=last36m&variable=n_fatal");
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getBody())
                .contains("9.9")                 // fresh value served, not the cached one
                .contains("\"totalTests\":4");
    }

    // ── GET /api/v1/hotspots/clusters ───────────────────────────────────────

    @Test
    void clusters_happyPath_featureCollection() {
        ResponseEntity<String> r = get("/api/v1/hotspots/clusters?window=last36m");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        assertThat(body)
                .contains("\"type\":\"FeatureCollection\"")
                .contains("\"clusterId\":\"last36m-001\"")
                .contains("\"nCells\":3")
                .contains("coordinates")
                .contains("\"publishedAt\"");
    }

    @Test
    void clusters_emptyWindow_returnsEmptyFeatures() {
        ResponseEntity<String> r = get("/api/v1/hotspots/clusters?window=2025");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("\"features\":[]");
    }

    @Test
    void clusters_badWindow_returns400() {
        assertThat(get("/api/v1/hotspots/clusters?window=1999").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void clusters_noVariable_returnsEveryVariable() {
        ResponseEntity<String> r = get("/api/v1/hotspots/clusters?window=last36m");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        // fixture: last36m has two n_fatal clusters (001, 002) and one n_injury (003)
        assertThat(body)
                .contains("\"clusterId\":\"last36m-001\"")
                .contains("\"clusterId\":\"last36m-003\"")
                .contains("\"variable\":\"n_fatal\"")
                .contains("\"variable\":\"n_injury\"");
    }

    @Test
    void clusters_variableFilter_isolatesOneOutcome() {
        ResponseEntity<String> r = get("/api/v1/hotspots/clusters?window=last36m&variable=n_injury");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        assertThat(body)
                .contains("\"clusterId\":\"last36m-003\"")
                .contains("\"variable\":\"n_injury\"")
                .contains("\"nCells\":2")
                // the two n_fatal clusters are filtered out
                .doesNotContain("\"clusterId\":\"last36m-001\"")
                .doesNotContain("\"clusterId\":\"last36m-002\"")
                .doesNotContain("\"variable\":\"n_fatal\"");
    }

    @Test
    void clusters_badVariable_returns400() {
        assertThat(get("/api/v1/hotspots/clusters?window=last36m&variable=n_bogus").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private static int countOccurrences(String text, String sub) {
        int n = 0, i = 0;
        while ((i = text.indexOf(sub, i)) != -1) { n++; i += sub.length(); }
        return n;
    }
}
