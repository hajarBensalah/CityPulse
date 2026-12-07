package dev.citypulse.kernel;

/**
 * The crash-count variables Gi* is computed over, matching the
 * hotspots.cell_gistar CHECK (variable IN (...)). The values are a partition of
 * injury outcomes plus the cyclist subset (see the cell_month_fact contract).
 * Extending this list is a contract change and requires a migration.
 */
public enum Variable {

    N_FATAL("n_fatal"),
    N_INJURY("n_injury"),
    N_NO_INJURY("n_no_injury"),
    N_CYCLIST_HURT("n_cyclist_hurt");

    private final String code;

    Variable(String code) {
        this.code = code;
    }

    /** The lowercase string stored in the database CHECK constraint. */
    public String code() {
        return code;
    }

    /**
     * @throws IllegalArgumentException if the code is null or not a known variable
     *                                  (surfaces as HTTP 400)
     */
    public static Variable fromCode(String code) {
        if (code != null) {
            for (Variable v : values()) {
                if (v.code.equals(code)) {
                    return v;
                }
            }
        }
        throw new IllegalArgumentException(
                "Unknown variable: " + code + ". Must be one of "
                        + "n_fatal, n_injury, n_no_injury, n_cyclist_hurt.");
    }
}
