package dev.citypulse.hotspots.geo;

import dev.citypulse.hotspots.geo.application.Bbox;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class BboxTest {

    private static final double MAX_AREA = 0.5;

    @Test
    void parse_validBbox() {
        Bbox b = Bbox.parse("-73.97,40.70,-73.95,40.72", MAX_AREA);
        assertThat(b.minLon()).isEqualTo(-73.97);
        assertThat(b.minLat()).isEqualTo(40.70);
        assertThat(b.maxLon()).isEqualTo(-73.95);
        assertThat(b.maxLat()).isEqualTo(40.72);
    }

    @Test
    void parse_nullOrBlankRejected() {
        assertThatThrownBy(() -> Bbox.parse(null, MAX_AREA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Bbox.parse("  ", MAX_AREA)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parse_wrongNumberOfParts() {
        assertThatThrownBy(() -> Bbox.parse("-73.97,40.70,-73.95", MAX_AREA))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("4 comma-separated");
    }

    @Test
    void parse_nonNumeric() {
        assertThatThrownBy(() -> Bbox.parse("a,b,c,d", MAX_AREA))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("numbers");
    }

    @Test
    void parse_outOfWgs84Range() {
        assertThatThrownBy(() -> Bbox.parse("-181,40.70,-73.95,40.72", MAX_AREA))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("WGS84");
        assertThatThrownBy(() -> Bbox.parse("-73.97,40.70,-73.95,91", MAX_AREA))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("WGS84");
    }

    @Test
    void parse_badOrderRejected() {
        assertThatThrownBy(() -> Bbox.parse("-73.95,40.70,-73.97,40.72", MAX_AREA))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("minLon<maxLon");
    }

    @Test
    void parse_areaOverflowRejected() {
        // 10x10 degrees = 100 deg^2, well over MAX_AREA
        assertThatThrownBy(() -> Bbox.parse("-80,30,-70,40", MAX_AREA))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds the maximum");
    }
}
