package dev.citypulse.kernel;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.*;

class MonthTest {

    @Test
    void first_of_month_accepted() {
        assertThatCode(() -> Month.of(2025, 1)).doesNotThrowAnyException();
    }

    @Test
    void non_first_day_rejected() {
        assertThatThrownBy(() -> new Month(LocalDate.of(2025, 1, 15)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("first day of the month");
    }

    @Test
    void null_rejected() {
        assertThatThrownBy(() -> new Month(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parse_roundtrip() {
        Month m = Month.parse("2025-06-01");
        assertThat(m.value()).isEqualTo(LocalDate.of(2025, 6, 1));
        assertThat(m.toString()).isEqualTo("2025-06-01");
    }

    @Test
    void equality_by_value() {
        assertThat(Month.of(2025, 6)).isEqualTo(Month.of(2025, 6));
    }
}
