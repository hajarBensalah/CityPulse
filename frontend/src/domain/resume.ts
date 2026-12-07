/**
 * Turns a cell summary into plain-French reading aids: place name, peak hours,
 * riskiest day, monthly trend, translated causes and the one-sentence summary.
 * Pure: no DOM, no network. Unit-tested in tests/resume.test.ts.
 */
import type { CellSummaryResponse, LabelCount, MonthEntry, TimeWindowCode } from '../api/types';
import { fr } from '../i18n/fr';

/** "BROOKLYN QUEENS EXPRESSWAY" → "Brooklyn Queens Expressway". */
export function titleCase(s: string): string {
  return s
    .toLowerCase()
    .replace(/(^|[\s\-/(])(\p{L})/gu, (_, sep: string, c: string) => sep + c.toUpperCase());
}

/** Readable place: "Woodside · Brooklyn Queens Expressway" (neighbourhood · main street). */
export function placeName(
  s: Pick<CellSummaryResponse, 'ntaName' | 'borough' | 'topStreets'>,
): string {
  const area = s.ntaName ?? (s.borough ? titleCase(s.borough) : null);
  const street = s.topStreets[0]?.label;
  const parts = [area, street ? titleCase(street) : null].filter(Boolean);
  return parts.join(' · ') || fr.place.outsideNeighbourhood;
}

/** Start hour of the busiest 2-hour slot (wraps past midnight), or null if empty. */
export function peakHour(hourOfDay: readonly number[]): number | null {
  let best = -1;
  let bestSum = 0;
  for (let h = 0; h < hourOfDay.length; h++) {
    const sum = (hourOfDay[h] ?? 0) + (hourOfDay[(h + 1) % hourOfDay.length] ?? 0);
    if (sum > bestSum) {
      best = h;
      bestSum = sum;
    }
  }
  return best < 0 ? null : best;
}

/** Index (0 = Monday) of the weekday with the most crashes, or null if empty. */
export function riskiestDay(weekday: readonly number[]): number | null {
  const max = Math.max(0, ...weekday);
  return max === 0 ? null : weekday.indexOf(max);
}

export type Trend = 'hausse' | 'baisse' | 'stable' | 'insuffisant';

/** Below this many events the halves are too noisy to call a trend. */
const MIN_TREND_EVENTS = 6;

/**
 * Compare the second half of a dense monthly series with the first half: ±20 %
 * is a rise / fall, anything in between is stable.
 */
export function trend(values: readonly number[]): Trend {
  const half = Math.floor(values.length / 2);
  const first = values.slice(0, half).reduce((a, b) => a + b, 0);
  const second = values.slice(values.length - half).reduce((a, b) => a + b, 0);
  if (half === 0 || first + second < MIN_TREND_EVENTS) return 'insuffisant';
  const change = (second - first) / Math.max(first, 1);
  if (change > 0.2) return 'hausse';
  if (change < -0.2) return 'baisse';
  return 'stable';
}

/** Sparse month rows → one value per month from `from` to `to` (missing = 0). */
export function denseMonthly(
  months: readonly MonthEntry[],
  key: 'nFatal' | 'nInjury' | 'nNoInjury' | 'nCyclistHurt',
  from: string,
  to: string,
): number[] {
  const byMonth = new Map(months.map((m) => [m.month.slice(0, 7), m[key]]));
  const out: number[] = [];
  let [y, m] = from.split('-').map(Number) as [number, number];
  const end = to.slice(0, 7);
  for (;;) {
    const ym = `${y}-${String(m).padStart(2, '0')}`;
    out.push(byMonth.get(ym) ?? 0);
    if (ym >= end) break;
    m = m === 12 ? 1 : m + 1;
    if (m === 1) y++;
  }
  return out;
}

export interface Cause {
  label: string;
  count: number;
  /** Share of all the cell's crashes, in whole percent. */
  pct: number;
}

/** Top causes in French, without the "no information" values. */
export function topCauses(factors: readonly LabelCount[], totalCrashes: number, n = 3): Cause[] {
  return factors
    .filter((f) => !(fr.ignoredFactors as readonly string[]).includes(f.label))
    .slice(0, n)
    .map((f) => ({
      label: fr.factors[f.label] ?? f.label,
      count: f.count,
      pct: totalCrashes > 0 ? Math.round((f.count / totalCrashes) * 100) : 0,
    }));
}

/** "Plus accidentée que X % des zones": share of the family ranked below this cell. */
export function percentBelow(rank: number, totalTests: number): number {
  if (totalTests <= 0) return 0;
  // floor so rank 1 of 7621 reads 99 %, never "100 %".
  return Math.floor(((totalTests - rank) / totalTests) * 100);
}

/** "en 3 ans" / "en 2024" / "en 18 mois", or '' when the range is unknown. */
export function periodPhrase(
  window: TimeWindowCode,
  from: string | null,
  to: string | null,
): string {
  if (/^\d{4}$/.test(window)) return fr.sentence.inYear(window);
  if (!from || !to) return '';
  const [fy, fm] = from.split('-').map(Number) as [number, number];
  const [ty, tm] = to.split('-').map(Number) as [number, number];
  const months = (ty - fy) * 12 + (tm - fm) + 1;
  return months % 12 === 0 ? fr.sentence.inYears(months / 12) : fr.sentence.inMonths(months);
}

/** First letter lower-cased, for a cause inside a sentence. */
function lowerFirst(s: string): string {
  return s.charAt(0).toLowerCase() + s.slice(1);
}

/**
 * "50 accidents en 3 ans, surtout entre 17 h et 19 h, principalement sur
 * Brooklyn Queens Expressway. Cause la plus fréquente : inattention du conducteur."
 */
export function summarySentence(s: CellSummaryResponse): string {
  const parts = [fr.counts.crashes(s.totalCrashes)];
  const period = periodPhrase(s.window, s.from, s.to);
  if (period) parts[0] += ` ${period}`;
  const peak = peakHour(s.hourOfDay);
  if (peak !== null) parts.push(fr.sentence.mostly(fr.sentence.hourRange(peak, (peak + 2) % 24)));
  const street = s.topStreets[0]?.label;
  if (street) parts.push(fr.sentence.mainlyOn(titleCase(street)));
  let text = `${parts.join(', ')}.`;
  const cause = topCauses(s.topFactors, s.totalCrashes, 1)[0];
  if (cause) text += ` ${fr.sentence.topCause(lowerFirst(cause.label))}`;
  return text;
}
