package dev.citypulse.kernel;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class VariableTest {

    @Test
    void fromCode_known() {
        assertThat(Variable.fromCode("n_fatal")).isEqualTo(Variable.N_FATAL);
        assertThat(Variable.fromCode("n_cyclist_hurt")).isEqualTo(Variable.N_CYCLIST_HURT);
    }

    @Test
    void code_roundTrip() {
        for (Variable v : Variable.values()) {
            assertThat(Variable.fromCode(v.code())).isEqualTo(v);
        }
    }

    @Test
    void fromCode_unknownRejected() {
        assertThatThrownBy(() -> Variable.fromCode("n_pedestrian"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown variable");
    }

    @Test
    void fromCode_nullRejected() {
        assertThatThrownBy(() -> Variable.fromCode(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
