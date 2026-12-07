/**
 * Typed HTTP client for the CityPulse backend.
 *
 * All calls go to same-origin `/api/v1/*` (the Vite dev server proxies them to
 * the Spring Boot app — see vite.config.ts). Errors are normalised into
 * {@link ApiError} so the UI can branch on `kind` (bad-request / not-found /
 * network / server) and show the right French message.
 */
import type {
  CellCrashesResponse,
  CellGistarResponse,
  CellMonthsResponse,
  CellResponse,
  CellSummaryResponse,
  ClustersResponse,
  FreshnessResponse,
  GistarLayerResponse,
  GistarResponse,
  PipelineRunSummary,
  ProblemDetail,
  Severity,
  TimeWindowCode,
  VariableCode,
  WindowsResponse,
} from './types';

export type ApiErrorKind = 'bad-request' | 'not-found' | 'server' | 'network';

/** A normalised error carrying the HTTP status (0 for network failures). */
export class ApiError extends Error {
  readonly kind: ApiErrorKind;
  readonly status: number;
  readonly detail: string | undefined;

  constructor(kind: ApiErrorKind, status: number, message: string, detail?: string) {
    super(message);
    this.name = 'ApiError';
    this.kind = kind;
    this.status = status;
    this.detail = detail;
  }
}

function kindForStatus(status: number): ApiErrorKind {
  if (status === 404) return 'not-found';
  if (status >= 400 && status < 500) return 'bad-request';
  return 'server';
}

async function request<T>(path: string, signal?: AbortSignal): Promise<T> {
  let res: Response;
  try {
    res = await fetch(path, { headers: { Accept: 'application/json' }, signal: signal ?? null });
  } catch (cause) {
    if (cause instanceof DOMException && cause.name === 'AbortError') throw cause;
    throw new ApiError('network', 0, 'Le serveur est injoignable.');
  }

  if (!res.ok) {
    let detail: string | undefined;
    try {
      const problem = (await res.json()) as ProblemDetail;
      detail = problem.detail ?? problem.title;
    } catch {
      detail = undefined;
    }
    throw new ApiError(kindForStatus(res.status), res.status, `HTTP ${res.status}`, detail);
  }

  return (await res.json()) as T;
}

const base = '/api/v1';

function qs(params: Record<string, string | number | undefined | null>): string {
  const sp = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null && v !== '') sp.set(k, String(v));
  }
  const s = sp.toString();
  return s ? `?${s}` : '';
}

export interface ApiClient {
  getGistar(args: {
    window: TimeWindowCode;
    variable: VariableCode;
    borough?: string;
    limit?: number;
    signal?: AbortSignal;
  }): Promise<GistarResponse>;
  getGistarLayer(args: {
    window: TimeWindowCode;
    variable: VariableCode;
    signal?: AbortSignal;
  }): Promise<GistarLayerResponse>;
  getCellGistar(args: {
    cellId: string;
    window: TimeWindowCode;
    variable: VariableCode;
    signal?: AbortSignal;
  }): Promise<CellGistarResponse>;
  getCellMonths(args: {
    cellId: string;
    from: string;
    to: string;
    signal?: AbortSignal;
  }): Promise<CellMonthsResponse>;
  getCellCrashes(args: {
    cellId: string;
    from?: string;
    to?: string;
    severity?: Severity;
    limit?: number;
    signal?: AbortSignal;
  }): Promise<CellCrashesResponse>;
  getCellSummary(args: {
    cellId: string;
    window: TimeWindowCode;
    variable: VariableCode;
    signal?: AbortSignal;
  }): Promise<CellSummaryResponse>;
  getClusters(args: {
    window: TimeWindowCode;
    variable?: VariableCode;
    signal?: AbortSignal;
  }): Promise<ClustersResponse>;
  getCell(args: { cellId: string; signal?: AbortSignal }): Promise<CellResponse>;
  getWindows(args?: { signal?: AbortSignal }): Promise<WindowsResponse>;
  getFreshness(args?: { signal?: AbortSignal }): Promise<FreshnessResponse>;
  getRuns(args?: {
    job?: string;
    limit?: number;
    signal?: AbortSignal;
  }): Promise<PipelineRunSummary[]>;
}

export const api: ApiClient = {
  getGistar: ({ window, variable, borough, limit, signal }) =>
    request<GistarResponse>(
      `${base}/hotspots/gistar${qs({ window, variable, borough, limit })}`,
      signal,
    ),

  getGistarLayer: ({ window, variable, signal }) =>
    request<GistarLayerResponse>(
      `${base}/hotspots/gistar/layer${qs({ window, variable })}`,
      signal,
    ),

  getCellGistar: ({ cellId, window, variable, signal }) =>
    request<CellGistarResponse>(
      `${base}/hotspots/cells/${encodeURIComponent(cellId)}/gistar${qs({ window, variable })}`,
      signal,
    ),

  getCellMonths: ({ cellId, from, to, signal }) =>
    request<CellMonthsResponse>(
      `${base}/hotspots/cells/${encodeURIComponent(cellId)}/months${qs({ from, to })}`,
      signal,
    ),

  getCellCrashes: ({ cellId, from, to, severity, limit, signal }) =>
    request<CellCrashesResponse>(
      `${base}/hotspots/cells/${encodeURIComponent(cellId)}/crashes${qs({ from, to, severity, limit })}`,
      signal,
    ),

  getCellSummary: ({ cellId, window, variable, signal }) =>
    request<CellSummaryResponse>(
      `${base}/hotspots/cells/${encodeURIComponent(cellId)}/summary${qs({ window, variable })}`,
      signal,
    ),

  getClusters: ({ window, variable, signal }) =>
    request<ClustersResponse>(`${base}/hotspots/clusters${qs({ window, variable })}`, signal),

  getCell: ({ cellId, signal }) =>
    request<CellResponse>(`${base}/geo/cells/${encodeURIComponent(cellId)}`, signal),

  getWindows: (args) => request<WindowsResponse>(`${base}/hotspots/windows`, args?.signal),

  getFreshness: (args) => request<FreshnessResponse>(`${base}/platform/freshness`, args?.signal),

  getRuns: (args) =>
    request<PipelineRunSummary[]>(
      `${base}/platform/runs${qs({ job: args?.job, limit: args?.limit })}`,
      args?.signal,
    ),
};
