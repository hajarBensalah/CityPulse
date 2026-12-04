/**
 * Turn the Gi* layer (cells with no geometry) into a GeoJSON FeatureCollection
 * of H3 cell polygons, and map z-scores to colours.
 *
 * The `/hotspots/gistar/layer` endpoint returns the whole family (~7,600 cells)
 * as `cellId` + stats, no geometry. The ids are standard H3 res-9 indexes, so
 * we reconstruct each cell's boundary client-side with h3-js — no per-cell geo
 * call. (`/hotspots/gistar` stays the source for the ranking list only; it caps
 * at 500 and the map must show the whole family.) See frontend/DECISIONS.md.
 */
import { cellToBoundary } from 'h3-js';
import type { GistarCell, GistarLayerCell } from '../api/types';

export interface HotspotFeatureProps {
  cellId: string;
  zScore: number;
  pValue: number;
  significant: boolean;
  /** Backend rule: a hotspot is a significant cell with a positive z-score. */
  hotspot: boolean;
}

export type HotspotFeature = GeoJSON.Feature<GeoJSON.Polygon, HotspotFeatureProps>;
export type HotspotCollection = GeoJSON.FeatureCollection<GeoJSON.Polygon, HotspotFeatureProps>;

/**
 * A hotspot = Benjamini-Hochberg-significant AND a positive (high) z-score.
 * Used by the ranking list, which reads the `/gistar` shape (`zScore`). The map
 * layer carries the backend's own `hotspot` flag, so it does not recompute this.
 */
export function isHotspot(cell: Pick<GistarCell, 'significant' | 'zScore'>): boolean {
  return cell.significant && cell.zScore > 0;
}

/** Build the closed [lng, lat] ring of an H3 cell as a GeoJSON Polygon. */
export function cellPolygon(cellId: string): GeoJSON.Polygon {
  // h3-js returns [lng, lat] pairs when formatAsGeoJson = true, but does not
  // close the ring; GeoJSON requires the first and last position to match.
  const ring = cellToBoundary(cellId, true);
  if (ring.length > 0) ring.push(ring[0]!);
  return { type: 'Polygon', coordinates: [ring] };
}

/** One layer cell → a polygon feature; the `cellId` doubles as the feature id. */
export function toFeature(cell: GistarLayerCell): HotspotFeature {
  return {
    type: 'Feature',
    id: cell.cellId,
    geometry: cellPolygon(cell.cellId),
    properties: {
      cellId: cell.cellId,
      zScore: cell.z,
      pValue: cell.p,
      significant: cell.significant,
      hotspot: cell.hotspot,
    },
  };
}

export function toFeatureCollection(cells: readonly GistarLayerCell[]): HotspotCollection {
  return { type: 'FeatureCollection', features: cells.map(toFeature) };
}

/**
 * Diverging colour ramp keyed on the z-score. Cold (blue) for low/negative
 * concentration, warm (red) for high. Breakpoints are the usual two-sided
 * normal critical values so the colour and the `significant` flag agree.
 */
export interface ColorStop {
  /** Upper bound (exclusive) for this bucket; Infinity for the last. */
  max: number;
  color: string;
}

export const Z_COLOR_STOPS: readonly ColorStop[] = [
  { max: -2.58, color: '#2166ac' }, // strongly cold
  { max: -1.96, color: '#4393c3' },
  { max: -1.0, color: '#92c5de' },
  { max: 1.0, color: '#f7f7d9' }, // ~neutral
  { max: 1.96, color: '#fdae61' },
  { max: 2.58, color: '#f46d43' },
  { max: 3.29, color: '#d73027' },
  { max: Infinity, color: '#a50026' }, // strongly hot
];

export function zScoreColor(z: number): string {
  for (const stop of Z_COLOR_STOPS) {
    if (z < stop.max) return stop.color;
  }
  return Z_COLOR_STOPS[Z_COLOR_STOPS.length - 1]!.color;
}

/**
 * MapLibre `step` expression input for a data-driven fill-color on the `zScore`
 * property. Returned as a flat array: [base, stop1Boundary, stop1Color, ...].
 */
export function zColorStepExpression(): (string | number)[] {
  const expr: (string | number)[] = [Z_COLOR_STOPS[0]!.color];
  for (let i = 1; i < Z_COLOR_STOPS.length; i++) {
    const prev = Z_COLOR_STOPS[i - 1]!;
    expr.push(prev.max, Z_COLOR_STOPS[i]!.color);
  }
  return expr;
}
