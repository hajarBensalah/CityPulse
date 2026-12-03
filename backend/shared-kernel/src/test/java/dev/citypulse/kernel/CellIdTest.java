package dev.citypulse.kernel;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class CellIdTest {

    @Test
    void valid_lowercase_15char_hex_accepted() {
        assertThatCode(() -> new CellId("892a100d67bffff")).doesNotThrowAnyException();
    }

    @Test
    void uppercase_hex_rejected() {
        assertThatThrownBy(() -> new CellId("892A100D67BFFFF"))
                .isInstanceOf(InvalidCellIdException.class)
                .hasMessageContaining("^[0-9a-f]{15}$");
    }

    @Test
    void too_short_rejected() {
        assertThatThrownBy(() -> new CellId("892a100d67bfff"))  // 14 chars
                .isInstanceOf(InvalidCellIdException.class);
    }

    @Test
    void too_long_rejected() {
        assertThatThrownBy(() -> new CellId("892a100d67bffffa"))  // 16 chars
                .isInstanceOf(InvalidCellIdException.class);
    }

    @Test
    void null_rejected() {
        assertThatThrownBy(() -> new CellId(null))
                .isInstanceOf(InvalidCellIdException.class);
    }

    @Test
    void non_hex_char_rejected() {
        assertThatThrownBy(() -> new CellId("892a100d67bfffg"))
                .isInstanceOf(InvalidCellIdException.class);
    }

    @Test
    void equality_by_value() {
        assertThat(new CellId("892a100d67bffff"))
                .isEqualTo(new CellId("892a100d67bffff"));
    }

    @Test
    void toString_returns_value() {
        assertThat(new CellId("892a100d67bffff").toString())
                .isEqualTo("892a100d67bffff");
    }
}
