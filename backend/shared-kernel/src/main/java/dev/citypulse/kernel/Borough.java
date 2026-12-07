package dev.citypulse.kernel;

/**
 * The five NYC boroughs, stored uppercase in ref.nta / ref.h3_cell and the
 * hotspots fact tables (matching the contract CHECK list).
 *
 * <p>Note: {@code UNKNOWN} (used by hotspots.unlocated_month) is deliberately
 * <em>not</em> a member here — this type represents real boroughs that a user
 * may filter geography by. Extending the DB CHECK list is a migration.
 */
public enum Borough {

    MANHATTAN("MANHATTAN"),
    BROOKLYN("BROOKLYN"),
    QUEENS("QUEENS"),
    BRONX("BRONX"),
    STATEN_ISLAND("STATEN ISLAND");

    private final String value;

    Borough(String value) {
        this.value = value;
    }

    /** The uppercase string stored in the database CHECK constraint. */
    public String value() {
        return value;
    }

    /**
     * Resolves a raw borough string (case-insensitive) to its enum constant.
     *
     * @throws IllegalArgumentException if the value is null or not one of the
     *                                  five boroughs (surfaces as HTTP 400)
     */
    public static Borough fromValue(String raw) {
        if (raw != null) {
            String normalized = raw.trim().toUpperCase();
            for (Borough b : values()) {
                if (b.value.equals(normalized)) {
                    return b;
                }
            }
        }
        throw new IllegalArgumentException(
                "Unknown borough: " + raw + ". Must be one of "
                        + "MANHATTAN, BROOKLYN, QUEENS, BRONX, STATEN ISLAND.");
    }
}
