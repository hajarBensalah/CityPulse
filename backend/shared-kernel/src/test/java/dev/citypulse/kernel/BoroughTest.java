package dev.citypulse.kernel;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class BoroughTest {

    @Test
    void fromValue_exactUppercase() {
        assertThat(Borough.fromValue("BROOKLYN")).isEqualTo(Borough.BROOKLYN);
    }

    @Test
    void fromValue_caseInsensitiveAndTrimmed() {
        assertThat(Borough.fromValue("  staten island  ")).isEqualTo(Borough.STATEN_ISLAND);
    }

    @Test
    void fromValue_unknownRejected() {
        assertThatThrownBy(() -> Borough.fromValue("JERSEY CITY"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown borough");
    }

    @Test
    void fromValue_nullRejected() {
        assertThatThrownBy(() -> Borough.fromValue(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void value_isUppercaseDbString() {
        assertThat(Borough.STATEN_ISLAND.value()).isEqualTo("STATEN ISLAND");
        assertThat(Borough.values()).hasSize(5);
    }
}
