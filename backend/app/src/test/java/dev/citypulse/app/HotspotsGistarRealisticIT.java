package dev.citypulse.app;

import dev.citypulse.hotspots.adapter.in.web.GistarResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test over the realistic Gi* fixture
 * ({@code fixtures/hotspots_gistar_realistic.sql}): 5 time_windows × 4 variables
 * dense over a 15-cell universe, true two-sided p-values, Benjamini-Hochberg
 * hotspots and connected clusters whose {@code cluster_id} is the contract's
 * {@code sha256('<window>|<variable>|<sorted cell_ids>')[:16]}.
 *
 * <p>The existing {@link HotspotsAnalyticsIT} pins the hand-computed 4-cell BH
 * example; this class exercises the larger, job-shaped dataset the frontend
 * runs against (same SQL seeded by {@code infra/postgres/dev-seed}).
 */
class HotspotsGistarRealisticIT extends BaseIntegrationTest {

    // Universe cells (real res-9 ids), see the fixture header.
    private static final String BK_SEED = "892a100ded7ffff";   // z=3.6, rank 1 in last36m/n_fatal
    private static final String HC = "892a104540bffff";        // non-NTA, in universe via a crash
    private static final String HX = "892a1075613ffff";        // non-NTA, no crash → outside universe
    private static final String UNKNOWN = "892afffffffffff";   // valid format, not in ref.h3_cell

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/hotspots_gistar_realistic.sql");
    }

    private ResponseEntity<String> get(String path) {
        return restTemplate.getForEntity(baseUrl() + path, String.class);
    }

    // ── /gistar: dense family, BH over the whole universe ───────────────────

    @Test
    void gistar_denseFamily_fifteenTestsFourSignificantHotspots() {
        ResponseEntity<String> r = get("/api/v1/hotspots/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        assertThat(body)
                .contains("\"window\":\"last36m\"")
                .contains("\"variable\":\"n_fatal\"")
                .contains("\"totalTests\":15")        // dense over the 15-cell universe
                .contains("\"cellId\":\"" + BK_SEED + "\"")
                .contains("\"rank\":1")
                .contains("\"provenance\"");
        // BH at alpha=0.05 makes exactly the 4 designed cells significant.
        assertThat(countOccurrences(body, "\"significant\":true")).isEqualTo(4);
        assertThat(countOccurrences(body, "\"significant\":false")).isEqualTo(11);
    }

    @Test
    void gistar_unpublishedSentinelNeverReturned() {
        ResponseEntity<String> r = get("/api/v1/hotspots/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getBody()).doesNotContain("999");   // z=999 sentinel in an unpublished run
    }

    @Test
    void gistar_everyWindowVariableFamilyIsDense() {
        for (String w : List.of("last36m", "2023", "2024", "2025", "2026")) {
            for (String v : List.of("n_fatal", "n_injury", "n_no_injury", "n_cyclist_hurt")) {
                ResponseEntity<String> r = get("/api/v1/hotspots/gistar?window=" + w + "&variable=" + v);
                assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(r.getBody())
                        .as("family %s/%s is dense over the 15-cell universe", w, v)
                        .contains("\"totalTests\":15");
            }
        }
    }

    // ── /gistar?borough keeps the family size (correction is universe-wide) ─

    @Test
    void gistar_boroughFilter_keepsTotalTests() {
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/gistar?window=last36m&variable=n_fatal&borough=BROOKLYN");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"totalTests\":15")
                .contains("BROOKLYN")
                .doesNotContain("MANHATTAN");
    }

    // ── per-cell Gi* ────────────────────────────────────────────────────────

    @Test
    void cellGistar_seedCell_isRankOneHotspot() {
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/cells/" + BK_SEED + "/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"hasData\":true")
                .contains("\"totalTests\":15")
                .contains("\"rank\":1")
                .contains("\"significant\":true")
                .contains("\"hotspot\":true");
    }

    @Test
    void cellGistar_crashUniverseCell_isScored() {
        // HC has no NTA but is in the universe via a crash; in last36m/n_no_injury
        // it is the single significant hotspot (its own 1-cell cluster).
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/cells/" + HC + "/gistar?window=last36m&variable=n_no_injury");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"hasData\":true")
                .contains("\"hotspot\":true");
    }

    @Test
    void cellGistar_cellOutsideUniverse_returns200HasDataFalse() {
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/cells/" + HX + "/gistar?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"hasData\":false")
                .contains("\"zScore\":null")
                .contains("\"hotspot\":null");
    }

    @Test
    void cellGistar_unknownCell_returns404() {
        assertThat(get("/api/v1/hotspots/cells/" + UNKNOWN + "/gistar?window=last36m&variable=n_fatal")
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ── /clusters: connected components, real sha256 cluster_id ─────────────

    @Test
    void clusters_last36m_hasFourClustersAcrossVariables() {
        ResponseEntity<String> r = get("/api/v1/hotspots/clusters?window=last36m");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        assertThat(body).contains("\"type\":\"FeatureCollection\"");
        // one cluster per variable in last36m (n_fatal 4, n_injury 3, n_no_injury 1, n_cyclist_hurt 2)
        assertThat(countOccurrences(body, "\"clusterId\"")).isEqualTo(4);
        assertThat(body)
                .contains("\"variable\":\"n_fatal\"")
                .contains("\"variable\":\"n_injury\"")
                .contains("\"variable\":\"n_no_injury\"")
                .contains("\"variable\":\"n_cyclist_hurt\"")
                .contains("\"nCells\":4")
                .contains("coordinates");
    }

    @Test
    void clusters_clusterId_isSha256OfWindowVariableSortedCells() {
        // n_fatal/last36m cluster = BK seed + its 3 hottest neighbours.
        List<String> members = List.of(
                "892a100d16fffff", "892a100de8bffff", "892a100de9bffff", BK_SEED);
        String expected = clusterId("last36m", "n_fatal", members);
        ResponseEntity<String> r = get("/api/v1/hotspots/clusters?window=last36m&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"clusterId\":\"" + expected + "\"")
                .contains("\"nCells\":4")
                .doesNotContain("\"variable\":\"n_injury\"");   // variable filter isolates
    }

    @Test
    void clusters_variableFilter_singletonCrashCell() {
        ResponseEntity<String> r = get(
                "/api/v1/hotspots/clusters?window=last36m&variable=n_no_injury");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        String expected = clusterId("last36m", "n_no_injury", List.of(HC));
        assertThat(countOccurrences(body, "\"clusterId\"")).isEqualTo(1);
        assertThat(body).contains("\"clusterId\":\"" + expected + "\"").contains("\"nCells\":1");
    }

    @Test
    void clusters_nonLast36mWindowAlsoHasClusters() {
        ResponseEntity<String> r = get("/api/v1/hotspots/clusters?window=2025&variable=n_fatal");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"nCells\":2")
                .contains(clusterId("2025", "n_fatal", List.of("892a100d16fffff", BK_SEED)));
    }

    @Test
    void clusters_windowWithNoHotspots_isEmpty() {
        ResponseEntity<String> r = get("/api/v1/hotspots/clusters?window=2023");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("\"features\":[]");
    }

    // ── cross-endpoint invariant: BH hotspots == cluster cells (all families) ─

    /**
     * Contract v1.2 / gistar-v1 (G5): the cells the backend calls hotspots
     * (z_score > 0 AND Benjamini-Hochberg significant at alpha) must be exactly
     * the cells inside {@code hotspots.cluster}. This exercises it end-to-end for
     * every (time_window, variable) family: the hotspot count comes from the real
     * {@code /gistar} API (so the backend's own BH runs), the published cluster
     * cell count from {@code hotspots.cluster.n_cells}. Clusters of one family
     * never share a cell (G5), so the per-cell set equality collapses to a count
     * equality here; membership identity is pinned by the sha256(cluster_id)
     * tests above and proven exhaustively on real data by
     * {@code docs/verify/verify-gistar-clusters.sql}.
     */
    @Test
    void everyFamily_backendHotspotCount_equalsClusterCellSum() {
        for (String w : List.of("last36m", "2023", "2024", "2025", "2026")) {
            for (String v : List.of("n_fatal", "n_injury", "n_no_injury", "n_cyclist_hurt")) {
                GistarResponse g = restTemplate.getForObject(
                        baseUrl() + "/api/v1/hotspots/gistar?window=" + w + "&variable=" + v + "&limit=500",
                        GistarResponse.class);
                assertThat(g).isNotNull();
                long hotspots = g.cells().stream()
                        .filter(c -> c.significant() && c.zScore() > 0)
                        .count();

                Integer clusterCells = jdbcClient.sql(
                                "SELECT COALESCE(sum(n_cells), 0) FROM hotspots.cluster "
                                        + "WHERE time_window = :w AND variable = :v")
                        .param("w", w).param("v", v)
                        .query(Integer.class).single();

                assertThat(clusterCells)
                        .as("family %s/%s: sum(cluster.n_cells) must equal backend BH hotspot count", w, v)
                        .isEqualTo((int) hotspots);
            }
        }
    }

    // ── contract v1.2: p_value is raw and two-sided, unchanged by the backend ─

    /**
     * The backend exposes {@code cell_gistar.p_value} verbatim: raw (no FDR
     * correction folded in — that lives only in {@code significant}) and
     * two-sided. Two-sidedness is self-evident here: two cells with equal |z| of
     * opposite sign (+0.8 and -0.8) carry the same p, and the rank-1 cell keeps
     * the fixture's exact stored p.
     */
    @Test
    void gistar_pValueIsRawAndTwoSided() {
        GistarResponse g = restTemplate.getForObject(
                baseUrl() + "/api/v1/hotspots/gistar?window=last36m&variable=n_fatal&limit=500",
                GistarResponse.class);
        assertThat(g).isNotNull();

        GistarResponse.Cell seed = cell(g, BK_SEED);          // z = 3.6
        assertThat(seed.zScore()).isEqualTo(3.6);
        assertThat(seed.pValue()).isEqualTo(0.0003182171803); // exact fixture value, unchanged

        GistarResponse.Cell zPos = cell(g, "892a100d2d7ffff"); // z = +0.8
        GistarResponse.Cell zNeg = cell(g, "892a100dec7ffff"); // z = -0.8
        assertThat(zPos.zScore()).isEqualTo(0.8);
        assertThat(zNeg.zScore()).isEqualTo(-0.8);
        // Two-sided: p depends on |z| only, so opposite signs give the same p.
        assertThat(zPos.pValue()).isEqualTo(zNeg.pValue()).isEqualTo(0.4237107972);
    }

    private static GistarResponse.Cell cell(GistarResponse g, String cellId) {
        return g.cells().stream()
                .filter(c -> c.cellId().equals(cellId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("cell not in family: " + cellId));
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** The contract's cluster_id: sha256('<window>|<variable>|<sorted cell_ids>')[:16]. */
    private static String clusterId(String window, String variable, List<String> cells) {
        String key = window + "|" + variable + "|"
                + String.join(",", cells.stream().sorted().toList());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.substring(0, 16);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static int countOccurrences(String text, String sub) {
        int n = 0, i = 0;
        while ((i = text.indexOf(sub, i)) != -1) { n++; i += sub.length(); }
        return n;
    }
}
