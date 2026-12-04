import type { TimeWindowCode } from '../api/types';
import { formatMonth } from './format';

/**
 * The five named windows the backend scores. The **codes** are the closed
 * contract set; the **date ranges** come from `GET /api/v1/hotspots/windows`
 * (contract v1.2 G2) — the backend owns them, so they are no longer computed
 * client-side. French **labels** stay here because the endpoint returns none.
 */
export const WINDOW_CODES: readonly TimeWindowCode[] = ['last36m', '2023', '2024', '2025', '2026'];

export const DEFAULT_WINDOW: TimeWindowCode = 'last36m';

const LABELS: Record<TimeWindowCode, string> = {
  last36m: '36 derniers mois',
  '2023': 'Année 2023',
  '2024': 'Année 2024',
  '2025': 'Année 2025',
  '2026': 'Année 2026',
};

export function windowLabel(code: TimeWindowCode): string {
  return LABELS[code] ?? code;
}

/** A resolved window range as first-of-month ISO dates; null until resolved. */
export interface WindowRange {
  from: string | null;
  to: string | null;
}

export interface WindowView {
  code: TimeWindowCode;
  label: string;
  range: WindowRange;
  /** Human range, e.g. "déc. 2023 – nov. 2026", or a fallback when unresolved. */
  rangeLabel: string;
}

/**
 * Immutable lookup over the ranges returned by `/hotspots/windows`. Built once
 * at startup from the API response and passed to the controls and side panel so
 * the whole UI labels maps with the exact dates the Gi* job used.
 */
export class WindowCatalog {
  private readonly ranges: Map<TimeWindowCode, WindowRange>;

  constructor(entries: { code: string; from: string | null; to: string | null }[]) {
    this.ranges = new Map();
    for (const e of entries) {
      if ((WINDOW_CODES as readonly string[]).includes(e.code)) {
        this.ranges.set(e.code as TimeWindowCode, { from: e.from, to: e.to });
      }
    }
  }

  range(code: TimeWindowCode): WindowRange {
    return this.ranges.get(code) ?? { from: null, to: null };
  }

  rangeLabel(code: TimeWindowCode): string {
    const { from, to } = this.range(code);
    if (!from || !to) return 'plage indisponible';
    return `${formatMonth(from)} – ${formatMonth(to)}`;
  }

  view(code: TimeWindowCode): WindowView {
    return {
      code,
      label: windowLabel(code),
      range: this.range(code),
      rangeLabel: this.rangeLabel(code),
    };
  }

  all(): WindowView[] {
    return WINDOW_CODES.map((code) => this.view(code));
  }
}
