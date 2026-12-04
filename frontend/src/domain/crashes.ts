/**
 * Crash-point domain helpers: severity palette/labels (shared by the map points,
 * the legend and the panel) plus small formatters for the crash popup and the
 * hour/weekday mini-charts. Pure — no DOM, no network. Unit-tested.
 */
import type { CrashProperties, Severity } from '../api/types';

export const SEVERITIES: readonly Severity[] = ['fatal', 'injury', 'no_injury'];

export interface SeverityMeta {
  label: string;
  /** Point colour on the map and the severity bar / legend swatch. */
  color: string;
}

/** Fatal red, injury orange, no-injury grey (brief's colour rule). */
export const SEVERITY_META: Record<Severity, SeverityMeta> = {
  fatal: { label: 'Mortel', color: '#d73027' },
  injury: { label: 'Avec blessés', color: '#fb8c00' },
  no_injury: { label: 'Sans blessé', color: '#9e9e9e' },
};

export function severityLabel(severity: string): string {
  return (SEVERITY_META as Record<string, SeverityMeta>)[severity]?.label ?? severity;
}

export function severityColor(severity: string): string {
  return (SEVERITY_META as Record<string, SeverityMeta>)[severity]?.color ?? '#9e9e9e';
}

/** French weekday labels, index 0=Monday .. 6=Sunday (matches the summary array). */
export const WEEKDAY_LABELS: readonly string[] = ['Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam', 'Dim'];

/** "HH:mm" from an "HH:mm:ss" time, or "—" when the source had no time. */
export function formatTime(time: string | null): string {
  if (!time) return '—';
  return time.slice(0, 5);
}

/** A readable location line for the crash popup: "ON & CROSS", "ON", or "—". */
export function crashLocation(p: Pick<CrashProperties, 'onStreet' | 'crossStreet'>): string {
  if (p.onStreet && p.crossStreet) return `${p.onStreet} & ${p.crossStreet}`;
  return p.onStreet ?? p.crossStreet ?? '—';
}

/** Short victims line, e.g. "1 tué · 2 blessés · 1 cycliste". Empty when none. */
export function victimsLine(p: CrashProperties): string {
  const parts: string[] = [];
  if (p.nKilled > 0) parts.push(`${p.nKilled} tué${p.nKilled > 1 ? 's' : ''}`);
  if (p.nInjured > 0) parts.push(`${p.nInjured} blessé${p.nInjured > 1 ? 's' : ''}`);
  if (p.nPedInjured > 0) parts.push(`${p.nPedInjured} piéton${p.nPedInjured > 1 ? 's' : ''}`);
  if (p.nCycInjured > 0) parts.push(`${p.nCycInjured} cycliste${p.nCycInjured > 1 ? 's' : ''}`);
  if (p.nMotoInjured > 0) parts.push(`${p.nMotoInjured} motard${p.nMotoInjured > 1 ? 's' : ''}`);
  return parts.join(' · ') || 'Aucun blessé';
}
