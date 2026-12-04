package dev.citypulse.hotspots.adapter.in.web;

import java.time.LocalDate;
import java.util.List;

/**
 * GET /api/v1/hotspots/windows. The calendar range each named Gi* time window
 * covers (contract v1.2 G2), as first-of-month dates. {@code last36m} carries
 * null {@code from}/{@code to} until a completeness run is published.
 */
public record WindowsResponse(
    List<Window> windows
) {
    public record Window(
        String code,
        LocalDate from,
        LocalDate to
    ) {}
}
