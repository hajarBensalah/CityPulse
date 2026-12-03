package dev.citypulse.hotspots.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One row from hotspots.month_completeness. */
public record MonthCompletenessRecord(
    LocalDate month,
    int nCrashes,
    BigDecimal baselineMedian,
    String status
) {}
