/**
 * Turn the Gi* layer (cells with no geometry) into a GeoJSON FeatureCollection
 * of H3 cell polygons tagged with their danger level.
 *
 * The `/hotspots/gistar/layer` endpoint returns the whole family (~7,600 cells)
 * as `cellId` + stats, no geometry. The ids are standard H3 res-9 indexes, so
 * we reconstruct each cell's boundary client-side with h3-js — no per-cell geo
 * call. (`/hotspots/gistar` stays the source for the ranking list only; it caps
 * at 500 and the map must show the whole family.) See frontend/DECISIONS.md.
 */
import { cellToBoundary } from 'h3-js';
import type { GistarLayerCell } from '../api/types';
import { niveauDanger, type NiveauCode } from './niveau';

export interface HotspotFeatureProps {
  cellId: string;
  zScore: number;
  pValue: number;
  significant: boolean;
  /** Backend rule: a hotspot is a significant cell with a positive z-score. */
  hotspot: boolean;
  /** Danger level, from the shared niveauDanger() rule; drives the fill colour. */
  niveau: NiveauCode;
}

export type HotspotFeature = GeoJSON.Feature<GeoJSON.Polygon, HotspotFeatureProps>;
export type HotspotCollection = GeoJSON.FeatureCollection<GeoJSON.Polygon, HotspotFeatureProps>;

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
      niveau: niveauDanger(cell.z, cell.significant).code,
    },
  };
}

export function toFeatureCollection(cells: readonly GistarLayerCell[]): HotspotCollection {
  return { type: 'FeatureCollection', features: cells.map(toFeature) };
}
