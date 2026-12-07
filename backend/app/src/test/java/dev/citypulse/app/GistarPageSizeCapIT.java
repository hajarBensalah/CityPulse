package dev.citypulse.app;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies the citypulse.hotspots.max-page-size cap returns 400, lowered to 2. */
@TestPropertySource(properties = "citypulse.hotspots.max-page-size=2")
class GistarPageSizeCapIT extends BaseIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void loadData() {
        loadFixture("fixtures/hotspots_gistar_sample.sql");
    }

    @Test
    void gistar_limitAboveCap_returns400() {
        ResponseEntity<String> r = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/gistar?window=last36m&variable=n_fatal&limit=3", String.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody()).contains("maximum page size");
    }

    @Test
    void gistar_limitWithinCap_ok() {
        ResponseEntity<String> r = restTemplate.getForEntity(
                baseUrl() + "/api/v1/hotspots/gistar?window=last36m&variable=n_fatal&limit=2", String.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
