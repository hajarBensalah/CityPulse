/**
 * Pure formatting helpers (French locale). Unit-tested in tests/format.test.ts.
 * No DOM, no network — safe to import anywhere.
 */
import type { DataNature } from '../api/types';

const NBSP = ' ';

/** French nature label for the provenance line. */
export function natureLabel(nature: DataNature): string {
  return nature === 'OBSERVED' ? 'OBSERVÉ' : 'CALCULÉ';
}

/** Round to a fixed number of decimals, French decimal comma. */
export function formatNumber(value: number, decimals = 2): string {
  return value.toLocaleString('fr-FR', {
    minimumFractionDigits: decimals,
    maximumFractionDigits: decimals,
  });
}

/** Format a p-value: scientific for very small, else fixed. */
export function formatPValue(p: number): string {
  if (p === 0) return '0';
  if (p < 0.001) return p.toExponential(1).replace('.', ',');
  return formatNumber(p, 3);
}

/** z-score with an explicit sign, e.g. "+3,60" / "−0,80". */
export function formatZScore(z: number): string {
  const sign = z > 0 ? '+' : z < 0 ? '−' : '';
  return sign + formatNumber(Math.abs(z), 2);
}

/** ISO date (yyyy-MM-dd) → "nov. 2026" style month label. */
export function formatMonth(iso: string): string {
  const [y, m] = iso.split('-');
  const date = new Date(Number(y), Number(m) - 1, 1);
  return date.toLocaleDateString('fr-FR', { month: 'short', year: 'numeric' });
}

/** ISO date → "30 nov. 2026". Returns "—" for null. */
export function formatDate(iso: string | null): string {
  if (!iso) return '—';
  const [y, m, d] = iso.split('-');
  const date = new Date(Number(y), Number(m) - 1, Number(d));
  return date.toLocaleDateString('fr-FR', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** ISO instant → short date-time, e.g. "4 déc. 2026, 09:20". */
export function formatInstant(iso: string | null): string {
  if (!iso) return '—';
  const date = new Date(iso);
  return date.toLocaleString('fr-FR', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export interface DataAge {
  days: number;
  label: string;
  /** 'ok' < 14 days, 'warn' 14–30, 'stale' > 30. Mirrors backend STALE at 14d. */
  level: 'ok' | 'warn' | 'stale';
}

/**
 * Age of the data from its `dataAsOf` date to `now`. The backend's own STALE
 * threshold is 14 days (citypulse.freshness.stale-threshold-days), reused here.
 */
export function dataAge(dataAsOf: string | null, now: Date = new Date()): DataAge | null {
  if (!dataAsOf) return null;
  const parts = dataAsOf.split('-');
  const asOf = new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]));
  const days = Math.max(0, Math.floor((now.getTime() - asOf.getTime()) / 86_400_000));
  const level = days > 30 ? 'stale' : days >= 14 ? 'warn' : 'ok';
  let label: string;
  if (days === 0) label = "aujourd'hui";
  else if (days === 1) label = 'il y a 1 jour';
  else label = `il y a ${days}${NBSP}jours`;
  return { days, label, level };
}
