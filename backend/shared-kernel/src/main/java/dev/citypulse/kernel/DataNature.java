package dev.citypulse.kernel;

/**
 * Every value surfaced by the platform carries one of these labels.
 * Prevents presenting an estimate as a measurement.
 */
public enum DataNature {

    /** Read as-is from a source dataset. */
    OBSERVED,

    /** Result of a deterministic formula applied to observed values. */
    CALCULATED,

    /** Depends on an assumption or model; always comes with an uncertainty interval. */
    ESTIMATED,

    /** Proposal generated from rules applied to the other three types. */
    RECOMMENDED
}
