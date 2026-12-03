package dev.citypulse.platform.application;

import dev.citypulse.platform.domain.model.GridLineage;
import dev.citypulse.platform.domain.model.PublishedRunEntry;
import dev.citypulse.platform.domain.model.SourceFreshness;

import java.util.List;

/** Response object for GET /api/v1/platform/freshness. */
public record FreshnessResponse(
    List<SourceFreshness> sources,
    List<PublishedRunEntry> publishedRuns,
    List<GridLineage> grid
) {}
