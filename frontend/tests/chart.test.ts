import { describe, expect, it } from 'vitest';
import { buildDistributionChart } from '../src/ui/chart';
import { WEEKDAY_LABELS } from '../src/domain/crashes';

function barHeights(svg: SVGElement): number[] {
  const out: number[] = [];
  svg.querySelectorAll('rect.chart-bar').forEach((r) => out.push(Number(r.getAttribute('height'))));
  return out;
}

describe('buildDistributionChart', () => {
  it('draws one bar per value and labels where requested', () => {
    const svg = buildDistributionChart([5, 0, 3, 8, 2, 1, 4], {
      ariaLabel: 'Accidents par jour de la semaine',
      labelAt: (i) => WEEKDAY_LABELS[i] ?? '',
      describe: (i, v) => `${WEEKDAY_LABELS[i]} : ${v}`,
    });
    expect(svg.getAttribute('role')).toBe('img');
    expect(svg.getAttribute('aria-label')).toContain('jour de la semaine');
    expect(svg.querySelectorAll('rect.chart-bar')).toHaveLength(7);
    // 7 weekday tick labels.
    expect(svg.querySelectorAll('text.chart-axis')).toHaveLength(7);
    // The tallest bar reaches some positive height.
    const heights = barHeights(svg);
    expect(Math.max(...heights)).toBeGreaterThan(0);
  });

  it('is safe on an all-zero distribution (no division by zero)', () => {
    const svg = buildDistributionChart(new Array<number>(24).fill(0), {
      ariaLabel: 'Accidents par heure',
      labelAt: (i) => (i % 6 === 0 ? `${i}h` : ''),
      describe: (i, v) => `${i} h : ${v}`,
    });
    expect(svg.querySelectorAll('rect.chart-bar')).toHaveLength(24);
    expect(barHeights(svg).every((h) => h === 0)).toBe(true);
    // Hour ticks at 0, 6, 12, 18.
    expect(svg.querySelectorAll('text.chart-axis')).toHaveLength(4);
  });
});
