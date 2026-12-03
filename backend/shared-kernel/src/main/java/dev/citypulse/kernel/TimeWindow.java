package dev.citypulse.kernel;

/**
 * Named time windows used in hotspots.cell_gistar and hotspots.cluster.
 * The backend knows the date range each name covers.
 * Extending this list is a contract change and requires a migration.
 */
public enum TimeWindow {

    LAST36M("last36m"),
    Y2023("2023"),
    Y2024("2024"),
    Y2025("2025"),
    Y2026("2026");

    private final String code;

    TimeWindow(String code) {
        this.code = code;
    }

    /** The lowercase string stored in the database CHECK constraint. */
    public String code() {
        return code;
    }

    public static TimeWindow fromCode(String code) {
        for (TimeWindow tw : values()) {
            if (tw.code.equals(code)) return tw;
        }
        throw new IllegalArgumentException("Unknown time window code: " + code);
    }
}
