package dev.citypulse.hotspots.geo.application;

/**
 * A validated WGS84 bounding box. Construct via {@link #parse}.
 *
 * @param minLon western longitude  (-180..180, &lt; maxLon)
 * @param minLat southern latitude  (-90..90,  &lt; maxLat)
 * @param maxLon eastern longitude
 * @param maxLat northern latitude
 */
public record Bbox(double minLon, double minLat, double maxLon, double maxLat) {

    /**
     * Parses and validates a {@code "minLon,minLat,maxLon,maxLat"} string.
     *
     * @param raw            the comma-separated bbox
     * @param maxAreaSqDeg   maximum allowed area in square degrees
     * @throws IllegalArgumentException on bad format, order, WGS84 range, or
     *                                  area overflow (surfaces as HTTP 400)
     */
    public static Bbox parse(String raw, double maxAreaSqDeg) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("bbox is required: minLon,minLat,maxLon,maxLat");
        }
        String[] parts = raw.split(",");
        if (parts.length != 4) {
            throw new IllegalArgumentException(
                    "bbox must have 4 comma-separated numbers: minLon,minLat,maxLon,maxLat. Got: " + raw);
        }

        double minLon, minLat, maxLon, maxLat;
        try {
            minLon = Double.parseDouble(parts[0].trim());
            minLat = Double.parseDouble(parts[1].trim());
            maxLon = Double.parseDouble(parts[2].trim());
            maxLat = Double.parseDouble(parts[3].trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bbox values must be numbers. Got: " + raw, e);
        }

        if (minLon < -180 || maxLon > 180 || minLat < -90 || maxLat > 90) {
            throw new IllegalArgumentException(
                    "bbox out of WGS84 range (lon -180..180, lat -90..90): " + raw);
        }
        if (minLon >= maxLon || minLat >= maxLat) {
            throw new IllegalArgumentException(
                    "bbox must have minLon<maxLon and minLat<maxLat: " + raw);
        }

        double area = (maxLon - minLon) * (maxLat - minLat);
        if (area > maxAreaSqDeg) {
            throw new IllegalArgumentException(
                    "bbox area " + area + " deg^2 exceeds the maximum of " + maxAreaSqDeg
                            + " deg^2; request a smaller area.");
        }
        return new Bbox(minLon, minLat, maxLon, maxLat);
    }
}
