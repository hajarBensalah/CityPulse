package dev.citypulse.hotspots.geo.domain.model;

/**
 * An H3 grid cell with geometry. {@code ntaCode} and {@code borough} are null
 * together for cells outside every NTA (water / out-of-bounds), per the
 * ref.h3_cell CHECK ((nta_code IS NULL) = (borough IS NULL)).
 *
 * <p>{@code geometryGeoJson} is the raw ST_AsGeoJSON text of the cell boundary.
 */
public record H3CellGeo(
    String cellId,
    String ntaCode,
    String borough,
    String gridVersion,
    String geometryGeoJson
) {}
