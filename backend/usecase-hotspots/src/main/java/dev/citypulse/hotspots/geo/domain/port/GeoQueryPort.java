package dev.citypulse.hotspots.geo.domain.port;

import dev.citypulse.hotspots.geo.domain.model.H3CellGeo;
import dev.citypulse.hotspots.geo.domain.model.Nta;
import dev.citypulse.hotspots.geo.domain.model.NtaDetail;

import java.util.List;
import java.util.Optional;

/** Read access to reference geography (ref.nta, ref.h3_cell). */
public interface GeoQueryPort {

    /**
     * NTAs ordered by code, optionally filtered to one borough.
     *
     * @param borough uppercase borough value, or null for all boroughs
     */
    List<Nta> findNtas(String borough);

    /**
     * One NTA with its boundary geometry as GeoJSON, simplified by
     * {@code simplifyToleranceDeg} degrees (0 = no simplification).
     */
    Optional<NtaDetail> findNtaDetail(String ntaCode, double simplifyToleranceDeg);

    /**
     * Cells whose geometry intersects the given WGS84 bounding box, capped at
     * {@code limit} rows (the caller passes maxCells + 1 to detect overflow).
     * Uses the GiST index via {@code geom && ST_MakeEnvelope(...)}.
     */
    List<H3CellGeo> findCellsByBbox(
            double minLon, double minLat, double maxLon, double maxLat, int limit);

    /** Cells belonging to one NTA, capped at {@code limit} rows. */
    List<H3CellGeo> findCellsByNta(String ntaCode, int limit);

    /** One cell by id, with its NTA/borough (nullable) and grid version. */
    Optional<H3CellGeo> findCell(String cellId);
}
