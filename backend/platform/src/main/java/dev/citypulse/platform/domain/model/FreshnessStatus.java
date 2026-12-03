package dev.citypulse.platform.domain.model;

public enum FreshnessStatus {

    /** data_as_of is within the stale threshold. */
    OK,

    /** data_as_of is older than the configured threshold (default 14 days). */
    STALE,

    /** data_as_of is null — freshness cannot be determined. */
    UNKNOWN
}
