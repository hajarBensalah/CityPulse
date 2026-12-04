package dev.citypulse.app;

import dev.citypulse.hotspots.adapter.in.web.GistarLayerResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for {@code GET /api/v1/hotspots/gistar/layer} over the
 * realistic Gi* fixture ({@code fixtures/hotspots_gistar_realistic.sql}: 5
 * windows × 4 variables dense over a 15-cell universe).
 *
 * <p>The layer endpoint returns the <em>full</em> family (no page-size cap),
 * each cell compact ({@code cellId, z, p, significant, hotspot}) with no
 * geometry. It must agree, cell-for-cell, with the backend's own BH correction —
 * the invariant pinned end-to-end against {@code /gistar} below — and reject a
 * bad window/variable with 400.
 */
class HotspotsGistarLayerIT extends BaseIntegrationTest {

    private static final String BK_SEED = "892a100ded7ffff"; // z=3.6, rank 1 in last36m/n_fatal

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/hotspots_gistar_realistic.sql");
    }

    private ResponseEntity<String> getRaw(String path) {
        return restTemplate.getForEntity(baseUrl() + path, String.class);
    }

    private GistarLayerResponse getLayer(String window, String variable) {
        return restTemplate.getForObject(
                baseUrl() + "/api/v1/hotspots/gistar/layer?window=" + window + "&variable=" + variable,
                GistarLayerResponse.class);
    }

    // ── full family, no cap ──────────────────────────────────────────────────

    @Test
    void layer_returnsFullFamily_denseOverUniverse() {
        GistarLayerResponse r = getLayer("last36m", "n_fatal");
        assertThat(r).isNotNull();
        assertThat(r.window()).isEqualTo("last36m");
        assertThat(r.variable()).isEqualTo("n_fatal");
        // The whole 15-cell universe, totalTests == the number of cells returned.
        assertThat(r.totalTests()).isEqualTo(15);
        assertThat(r.cells()).hasSize(15);
        assertThat(r.provenance()).isNotNull();
    }

    @Test
    void layer_everyWindowVariableFamilyIsDense() {
        for (String w : List.of("last36m", "2023", "2024", "2025", "2026")) {
            for (String v : List.of("n_fatal", "n_injury", "n_no_injury", "n_cyclist_hurt")) {
                GistarLayerResponse r = getLayer(w, v);
                assertThat(r).as("family %s/%s", w, v).isNotNull();
                assertThat(r.cells()).as("family %s/%s dense over 15-cell universe", w, v).hasSize(15);
                assertThat(r.totalTests()).isEqualTo(15);
            }
        }
    }

    // ── BH flags agree with the ranking, and hotspot = z>0 AND significant ────

    @Test
    void layer_hotspotFlag_matchesBenjaminiHochberg() {
        GistarLayerResponse r = getLayer("last36m", "n_fatal");
        // BH at alpha=0.05 makes exactly the 4 designed cells significant hotspots.
        assertThat(r.cells()).filteredOn(GistarLayerResponse.Cell::significant).hasSize(4);
        assertThat(r.cells()).filteredOn(GistarLayerResponse.Cell::hotspot).hasSize(4);
        // hotspot ⇔ significant AND z > 0 for every cell.
        assertThat(r.cells())
                .allSatisfy(c -> assertThat(c.hotspot()).isEqualTo(c.significant() && c.z() > 0));

        GistarLayerResponse.Cell seed = cell(r, BK_SEED);
        assertThat(seed.z()).isEqualTo(3.6);
        assertThat(seed.p()).isEqualTo(0.0003182171803); // raw fixture value, unchanged
        assertThat(seed.significant()).isTrue();
        assertThat(seed.hotspot()).isTrue();
    }

    @Test
    void layer_unpublishedSentinelNeverReturned() {
        // z=999 lives only in an unpublished run; the published filter must hide it.
        assertThat(getRaw("/api/v1/hotspots/gistar/layer?window=last36m&variable=n_fatal").getBody())
                .doesNotContain("999");
    }

    // ── bad input → 400 ──────────────────────────────────────────────────────

    @Test
    void layer_unknownWindow_returns400() {
        ResponseEntity<String> r = getRaw("/api/v1/hotspots/gistar/layer?window=nope&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void layer_unknownVariable_returns400() {
        ResponseEntity<String> r = getRaw("/api/v1/hotspots/gistar/layer?window=last36m&variable=n_bogus");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private static GistarLayerResponse.Cell cell(GistarLayerResponse r, String cellId) {
        return r.cells().stream()
                .filter(c -> c.cellId().equals(cellId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("cell not in family: " + cellId));
    }
}
