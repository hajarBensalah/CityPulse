import type { TimeWindowCode } from '../api/types';

/**
 * The five named windows the backend scores (contracts/db/hotspots-v1.md).
 * The backend owns the date ranges; it exposes no `/windows` endpoint
 * (see frontend/API-GAPS.md), so the ranges below are derived client-side for
 * the monthly-counts chart only — they must match the backend's definitions.
 *
 * `last36m` is a rolling 36-month window ending at the current month; the
 * explicit years are calendar years.
 */
export interface WindowDef {
  code: TimeWindowCode;
  label: string;
  /** Inclusive [from, to] first-of-month bounds for the monthly chart. */
  range(now: Date): { from: string; to: string };
}

function firstOfMonth(year: number, month0: number): string {
  const m = String(month0 + 1).padStart(2, '0');
  return `${year}-${m}-01`;
}

function yearRange(year: number): (now: Date) => { from: string; to: string } {
  return () => ({ from: `${year}-01-01`, to: `${year}-12-01` });
}

export const WINDOWS: readonly WindowDef[] = [
  {
    code: 'last36m',
    label: '36 derniers mois',
    range: (now) => {
      const to = firstOfMonth(now.getFullYear(), now.getMonth());
      const start = new Date(now.getFullYear(), now.getMonth() - 35, 1);
      return { from: firstOfMonth(start.getFullYear(), start.getMonth()), to };
    },
  },
  { code: '2023', label: 'Année 2023', range: yearRange(2023) },
  { code: '2024', label: 'Année 2024', range: yearRange(2024) },
  { code: '2025', label: 'Année 2025', range: yearRange(2025) },
  { code: '2026', label: 'Année 2026', range: yearRange(2026) },
];

export const DEFAULT_WINDOW: TimeWindowCode = 'last36m';

export function windowLabel(code: TimeWindowCode): string {
  return WINDOWS.find((w) => w.code === code)?.label ?? code;
}
