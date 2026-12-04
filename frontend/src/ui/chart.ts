import type { MonthEntry } from '../api/types';
import type { VariableDef } from '../domain/variables';
import { formatMonth } from '../domain/format';

const SVG = 'http://www.w3.org/2000/svg';

/**
 * A compact bar chart of monthly counts for the selected variable. Sparse
 * months (no backend row) are simply absent, matching the fact-table contract.
 * Returns an inline SVG sized to its container width via viewBox.
 */
export function buildMonthlyChart(months: MonthEntry[], variable: VariableDef): SVGElement {
  const width = 280;
  const height = 110;
  const padBottom = 18;
  const padTop = 6;
  const svg = document.createElementNS(SVG, 'svg');
  svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
  svg.setAttribute('class', 'monthly-chart');
  svg.setAttribute('role', 'img');
  svg.setAttribute('aria-label', `Comptes mensuels — ${variable.label}`);

  if (months.length === 0) {
    const t = document.createElementNS(SVG, 'text');
    t.setAttribute('x', String(width / 2));
    t.setAttribute('y', String(height / 2));
    t.setAttribute('text-anchor', 'middle');
    t.setAttribute('class', 'chart-empty');
    t.textContent = 'Aucune donnée mensuelle';
    svg.append(t);
    return svg;
  }

  const values = months.map((m) => m[variable.monthKey]);
  const max = Math.max(1, ...values);
  const n = months.length;
  const gap = 2;
  const barW = (width - gap * (n - 1)) / n;
  const plotH = height - padBottom - padTop;

  months.forEach((m, i) => {
    const v = m[variable.monthKey];
    const h = (v / max) * plotH;
    const x = i * (barW + gap);
    const y = padTop + (plotH - h);

    const rect = document.createElementNS(SVG, 'rect');
    rect.setAttribute('x', x.toFixed(1));
    rect.setAttribute('y', y.toFixed(1));
    rect.setAttribute('width', barW.toFixed(1));
    rect.setAttribute('height', Math.max(0, h).toFixed(1));
    rect.setAttribute('class', 'chart-bar');
    const title = document.createElementNS(SVG, 'title');
    title.textContent = `${formatMonth(m.month)} : ${v}`;
    rect.append(title);
    svg.append(rect);
  });

  // Min/max month labels only, to avoid clutter.
  const first = months[0]!;
  const last = months[n - 1]!;
  svg.append(axisLabel(formatMonth(first.month), 0, height - 4, 'start'));
  if (n > 1) svg.append(axisLabel(formatMonth(last.month), width, height - 4, 'end'));
  svg.append(axisLabel(`max ${max}`, width, padTop + 6, 'end'));

  return svg;
}

function axisLabel(text: string, x: number, y: number, anchor: string): SVGTextElement {
  const t = document.createElementNS(SVG, 'text');
  t.setAttribute('x', String(x));
  t.setAttribute('y', String(y));
  t.setAttribute('text-anchor', anchor);
  t.setAttribute('class', 'chart-axis');
  t.textContent = text;
  return t;
}
