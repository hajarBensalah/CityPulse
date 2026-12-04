/**
 * Typed mirror of the CityPulse backend contract (read side, Use Case 1).
 *
 * Hand-written from the Spring Boot controllers + OpenAPI examples rather than
 * generated, because the backend's springdoc document was not reachable at
 * build time and the surface is small and stable. Field names match the Jackson
 * output exactly (camelCase). See frontend/DECISIONS.md.
 *
 * Sources of truth:
 *  - contracts/db/hotspots-v1.md (v1.1)
 *  - backend/.../adapter/in/web/*.java (DTO records + @ApiResponse examples)
 */

/** Named analysis windows. Closed set — extending it is a backend contract change. */
export type TimeWindowCode = 'last36m' | '2023' | '2024' | '2025' | '2026';

/** Outcome variables scored by Gi*. `n_cyclist_hurt` is a subset of the others. */
export type VariableCode = 'n_fatal' | 'n_injury' | 'n_no_injury' | 'n_cyclist_hurt';

export type Borough = 'MANHATTAN' | 'BROOKLYN' | 'QUEENS' | 'BRONX' | 'STATEN ISLAND';

/** Provenance block shared by the data endpoints. Null when a response is empty. */
export interface Provenance {
  runId: string;
  publishedAt: string; // ISO-8601 instant
  dataAsOf: string | null; // ISO date (yyyy-MM-dd)
}

export type DataNature = 'OBSERVED' | 'CALCULATED';

// ---- GET /api/v1/hotspots/gistar ---------------------------------------

export interface GistarCell {
  cellId: string;
  borough: string | null;
  zScore: number;
  pValue: number;
  significant: boolean;
  rank: number;
}

export interface GistarResponse {
  window: TimeWindowCode;
  variable: VariableCode;
  alpha: number;
  totalTests: number;
  provenance: Provenance | null;
  cells: GistarCell[];
}

// ---- GET /api/v1/hotspots/gistar/layer ---------------------------------

/**
 * One cell of the full Gi* family, compact (short field names) because the
 * array can hold ~7,600 entries. `hotspot` is the backend's own derived flag
 * (z > 0 AND Benjamini-Hochberg significant); no geometry (the client rebuilds
 * the H3 boundary from `cellId`) and no `rank` (the layer is unranked).
 */
export interface GistarLayerCell {
  cellId: string;
  z: number;
  p: number;
  significant: boolean;
  hotspot: boolean;
}

export interface GistarLayerResponse {
  window: TimeWindowCode;
  variable: VariableCode;
  totalTests: number;
  provenance: Provenance | null;
  cells: GistarLayerCell[];
}

// ---- GET /api/v1/hotspots/cells/{cellId}/gistar ------------------------

export interface CellGistarResponse {
  cellId: string;
  window: TimeWindowCode;
  variable: VariableCode;
  hasData: boolean;
  alpha: number;
  totalTests: number;
  zScore: number | null;
  pValue: number | null;
  significant: boolean | null;
  hotspot: boolean | null;
  rank: number | null;
  provenance: Provenance | null;
}

// ---- GET /api/v1/hotspots/cells/{cellId}/months ------------------------

export interface MonthEntry {
  month: string; // ISO date, first of month
  nFatal: number;
  nInjury: number;
  nNoInjury: number;
  nCyclistHurt: number;
}

export interface CellMonthsResponse {
  cellId: string;
  nature: DataNature;
  provenance: Provenance | null;
  months: MonthEntry[];
}

// ---- GET /api/v1/hotspots/clusters (GeoJSON) ---------------------------

export interface ClusterProperties {
  clusterId: string;
  timeWindow: TimeWindowCode;
  variable: VariableCode;
  nCells: number;
  runId: string | null;
  publishedAt: string | null;
}

export type GeoJsonGeometry = {
  type: string;
  coordinates: unknown;
};

export interface ClusterFeature {
  type: 'Feature';
  geometry: GeoJsonGeometry;
  properties: ClusterProperties;
}

export interface ClustersResponse {
  type: 'FeatureCollection';
  features: ClusterFeature[];
}

// ---- GET /api/v1/hotspots/windows --------------------------------------

export interface WindowRangeDto {
  code: string;
  /** First-of-month ISO date; null for last36m until a completeness run exists. */
  from: string | null;
  to: string | null;
}

export interface WindowsResponse {
  windows: WindowRangeDto[];
}

// ---- GET /api/v1/geo/cells/{cellId} ------------------------------------

export interface CellResponse {
  cellId: string;
  ntaCode: string | null;
  borough: string | null;
  gridVersion: string;
  geometry: GeoJsonGeometry;
}

// ---- GET /api/v1/platform/freshness ------------------------------------

export type FreshnessStatus = 'OK' | 'STALE' | 'UNKNOWN';

export interface SourceFreshness {
  source: string;
  retrievedAt: string;
  dataAsOf: string | null;
  status: FreshnessStatus;
}

export interface PublishedRunEntry {
  tableName: string;
  runId: string;
  publishedAt: string;
}

export interface GridLineage {
  tableName: string;
  runId: string;
  publishedAt: string;
  gridVersion: string;
  h3Resolution: number;
}

export interface FreshnessResponse {
  sources: SourceFreshness[];
  publishedRuns: PublishedRunEntry[];
  grid: GridLineage[];
}

// ---- GET /api/v1/platform/runs -----------------------------------------

export interface PipelineRunSummary {
  runId: string;
  job: string;
  gitSha: string;
  sparkVersion: string;
  sedonaVersion: string;
  methodVersion: string;
  gridVersion: string;
  h3Resolution: number;
  rowsRead: number | null;
  rowsValid: number | null;
  rowsRejected: number | null;
  status: string;
  errorMessage: string | null;
  startedAt: string;
  finishedAt: string | null;
}

// ---- RFC 9457 problem detail (error bodies) ----------------------------

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
}
