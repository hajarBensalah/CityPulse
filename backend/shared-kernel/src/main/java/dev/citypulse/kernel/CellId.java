package dev.citypulse.kernel;

import java.util.regex.Pattern;

/** Lowercase H3 resolution-9 cell identifier. Format: ^[0-9a-f]{15}$. */
public final class CellId {

    private static final Pattern FORMAT = Pattern.compile("^[0-9a-f]{15}$");

    private final String value;

    public CellId(String value) {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidCellIdException(
                    "Cell ID must match ^[0-9a-f]{15}$ (lowercase hex, 15 chars). Got: " + value);
        }
        this.value = value;
    }

    public String value() {
        return value;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof CellId c && c.value.equals(value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return value;
    }
}
