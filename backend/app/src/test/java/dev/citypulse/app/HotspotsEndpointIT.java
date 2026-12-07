package dev.citypulse.app;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotsEndpointIT extends BaseIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/hotspots_sample.sql");
    }

    // ── GET /api/v1/hotspots/cells/{cellId}/months ──────────────────────────

    @Test
    void getCellMonths_happyPath_returns6Months() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/cells/892a100d67bffff/months?from=2026-05-01&to=2026-10-01",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType())
                .isNotNull()
                .satisfies(ct -> assertThat(ct.isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue());

        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"cellId\":\"892a100d67bffff\"");
        assertThat(body).contains("\"nature\":\"OBSERVED\"");
        assertThat(body).contains("\"provenance\"");
        assertThat(body).contains("\"runId\"");
        // 6 months of data
        assertThat(body).contains("2026-05-01");
        assertThat(body).contains("2026-10-01");
    }

    @Test
    void getCellMonths_invalidCellId_returns400ProblemJson() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/cells/INVALID_CELL/months?from=2026-05-01&to=2026-10-01",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType())
                .isNotNull()
                .satisfies(ct -> assertThat(ct.toString()).contains("application/problem+json"));

        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"title\":\"Invalid Cell ID\"");
        assertThat(body).contains("\"status\":400");
    }

    @Test
    void getCellMonths_unknownCell_returns404ProblemJson() {
        // Valid format but not in ref.h3_cell
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/cells/0123456789abcde/months?from=2026-05-01&to=2026-10-01",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType())
                .isNotNull()
                .satisfies(ct -> assertThat(ct.toString()).contains("application/problem+json"));

        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"title\":\"Cell Not Found\"");
        assertThat(body).contains("\"status\":404");
    }

    @Test
    void getCellMonths_unpublishedStagingRowsAreNotReturned() {
        // The fixture loads an unpublished run (dddddddd-...) with n_fatal=99
        // for cell 892a100d67bffff, month 2026-10-01. The published run has n_fatal=2.
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/cells/892a100d67bffff/months?from=2026-10-01&to=2026-10-01",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        // n_fatal=99 from staging must NOT appear; n_fatal=2 from published run must appear
        assertThat(body).doesNotContain("\"nFatal\":99");
        assertThat(body).contains("\"nFatal\":2");
    }

    // ── GET /api/v1/hotspots/data-quality ───────────────────────────────────

    @Test
    void getDataQuality_happyPath_allBoroughs() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/data-quality",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("\"unlocatedMonths\"");
        assertThat(body).contains("\"monthCompleteness\"");
        assertThat(body).contains("BROOKLYN");
        assertThat(body).contains("MANHATTAN");
    }

    @Test
    void getDataQuality_boroughFilter_returnsOnlyThatBorough() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/data-quality?borough=BROOKLYN",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("BROOKLYN");
        assertThat(body).doesNotContain("MANHATTAN");
    }

    @Test
    void getDataQuality_incompleteMonthFlagged() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/data-quality",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        // The fixture has 2026-10-01 as INCOMPLETE_MONTH
        assertThat(body).contains("INCOMPLETE_MONTH");
    }

    // ── GET /api/v1/hotspots/windows (contract v1.2 G2) ─────────────────────

    @Test
    void getWindows_yearWindows_spanJanToDec() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/windows", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body)
                .contains("{\"code\":\"2024\",\"from\":\"2024-01-01\",\"to\":\"2024-12-01\"}")
                .contains("{\"code\":\"2026\",\"from\":\"2026-01-01\",\"to\":\"2026-12-01\"}");
    }

    @Test
    void getWindows_last36m_endsAtLatestCompleteMonth_excludingIncomplete() {
        // The fixture's latest COMPLETE month is 2026-09 (2026-10 is INCOMPLETE_MONTH),
        // so last36m must be 2023-10-01 .. 2026-09-01 and must not end at 2026-10.
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/windows", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body).contains("{\"code\":\"last36m\",\"from\":\"2023-10-01\",\"to\":\"2026-09-01\"}");
    }
}
