package dev.citypulse.app;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies the citypulse.geo.max-cells cap returns 400, with the cap lowered to 2. */
@TestPropertySource(properties = "citypulse.geo.max-cells=2")
class GeoCellCapIT extends BaseIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/geo_sample.sql");
    }

    @Test
    void getCells_exceedingCap_returns400() {
        // BK0101 contains well more than 2 real res-9 cells in the fixture.
        ResponseEntity<String> r = restTemplate.getForEntity(
                baseUrl() + "/api/v1/geo/cells?nta=BK0101", String.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody()).contains("more than 2");
    }
}
