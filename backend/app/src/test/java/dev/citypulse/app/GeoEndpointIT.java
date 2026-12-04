package dev.citypulse.app;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class GeoEndpointIT extends BaseIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/geo_sample.sql");
    }

    private ResponseEntity<String> get(String path) {
        return restTemplate.getForEntity(baseUrl() + path, String.class);
    }

    // ── GET /api/v1/geo/ntas ────────────────────────────────────────────────

    @Test
    void listNtas_all_returnsBothBoroughs() {
        ResponseEntity<String> r = get("/api/v1/geo/ntas");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("BK0101").contains("MN2501")
                .contains("BROOKLYN").contains("MANHATTAN");
    }

    @Test
    void listNtas_boroughFilter_returnsOnlyThatBorough() {
        ResponseEntity<String> r = get("/api/v1/geo/ntas?borough=brooklyn"); // case-insensitive
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("BK0101").doesNotContain("MN2501");
    }

    @Test
    void listNtas_invalidBorough_returns400() {
        ResponseEntity<String> r = get("/api/v1/geo/ntas?borough=JERSEY");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getHeaders().getContentType().toString()).contains("application/problem+json");
    }

    // ── GET /api/v1/geo/ntas/{ntaCode} ──────────────────────────────────────

    @Test
    void getNta_happyPath_returnsGeoJsonGeometry() {
        ResponseEntity<String> r = get("/api/v1/geo/ntas/BK0101");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"ntaCode\":\"BK0101\"")
                .contains("\"borough\":\"BROOKLYN\"")
                .contains("\"geometry\"")
                .contains("MultiPolygon")
                .contains("coordinates");
    }

    @Test
    void getNta_withSimplify_ok() {
        ResponseEntity<String> r = get("/api/v1/geo/ntas/BK0101?simplify=0.0005");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("coordinates");
    }

    @Test
    void getNta_simplifyOutOfRange_returns400() {
        ResponseEntity<String> r = get("/api/v1/geo/ntas/BK0101?simplify=0.5");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void getNta_unknown_returns404() {
        ResponseEntity<String> r = get("/api/v1/geo/ntas/ZZ9999");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody()).contains("\"title\":\"NTA Not Found\"");
    }

    // ── GET /api/v1/geo/cells ───────────────────────────────────────────────

    @Test
    void getCells_byBbox_returnsFeatureCollection() {
        ResponseEntity<String> r = get("/api/v1/geo/cells?bbox=-73.962,40.708,-73.948,40.722");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"type\":\"FeatureCollection\"")
                .contains("\"type\":\"Feature\"")
                .contains("\"cellId\"")
                .contains("\"borough\":\"BROOKLYN\"")
                .contains("Polygon");
    }

    @Test
    void getCells_byNta_returnsOnlyThatNtasCells() {
        ResponseEntity<String> r = get("/api/v1/geo/cells?nta=BK0101");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("\"ntaCode\":\"BK0101\"");
    }

    @Test
    void getCells_harborBbox_hasNullNtaFeatures() {
        ResponseEntity<String> r = get("/api/v1/geo/cells?bbox=-74.045,40.600,-74.035,40.610");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"type\":\"FeatureCollection\"")
                .contains("\"ntaCode\":null")
                .contains("\"borough\":null");
    }

    @Test
    void getCells_neitherParam_returns400() {
        assertThat(get("/api/v1/geo/cells").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void getCells_bothParams_returns400() {
        assertThat(get("/api/v1/geo/cells?bbox=-73.962,40.708,-73.948,40.722&nta=BK0101")
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void getCells_badBbox_returns400() {
        assertThat(get("/api/v1/geo/cells?bbox=foo,bar").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void getCells_bboxAreaTooLarge_returns400() {
        // 1° × 2° = 2 deg² well over the 0.5 deg² default cap.
        ResponseEntity<String> r = get("/api/v1/geo/cells?bbox=-74.0,40.0,-73.0,42.0");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody()).contains("area");
    }

    // ── GET /api/v1/geo/cells/{cellId} ──────────────────────────────────────

    @Test
    void getCell_happyPath_withNta() {
        String cellId = jdbcClient.sql(
                        "SELECT cell_id FROM ref.h3_cell WHERE nta_code = 'BK0101' ORDER BY cell_id LIMIT 1")
                .query(String.class).single();

        ResponseEntity<String> r = get("/api/v1/geo/cells/" + cellId);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"cellId\":\"" + cellId + "\"")
                .contains("\"borough\":\"BROOKLYN\"")
                .contains("\"gridVersion\":\"h3-4.1.1/nyc-bbox-v1\"")
                .contains("Polygon");
    }

    @Test
    void getCell_nullNtaCell_returnsNullNtaAndBorough() {
        String cellId = jdbcClient.sql(
                        "SELECT cell_id FROM ref.h3_cell WHERE nta_code IS NULL ORDER BY cell_id LIMIT 1")
                .query(String.class).single();

        ResponseEntity<String> r = get("/api/v1/geo/cells/" + cellId);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
                .contains("\"ntaCode\":null")
                .contains("\"borough\":null");
    }

    @Test
    void getCell_badFormat_returns400() {
        ResponseEntity<String> r = get("/api/v1/geo/cells/INVALID_CELL");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody()).contains("\"title\":\"Invalid Cell ID\"");
    }

    @Test
    void getCell_unknownValidFormat_returns404() {
        ResponseEntity<String> r = get("/api/v1/geo/cells/0123456789abcde");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody()).contains("\"title\":\"Cell Not Found\"");
    }
}
