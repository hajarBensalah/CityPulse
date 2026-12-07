import { api } from '../api/client';
import { cellSummary } from '../api/summaryCache';
import type {
  CellCrashesResponse,
  CellMonthsResponse,
  CellSummaryResponse,
  CrashFeature,
  Severity,
} from '../api/types';
import { VARIABLES, variableLabel } from '../domain/variables';
import { windowLabel, type WindowCatalog } from '../domain/windows';
import { formatNumber, formatPValue, formatZScore } from '../domain/format';
import { SEVERITIES, SEVERITY_META, severityLabel, WEEKDAY_LABELS } from '../domain/crashes';
import { niveauDanger } from '../domain/niveau';
import {
  denseMonthly,
  peakHour,
  percentBelow,
  placeName,
  riskiestDay,
  summarySentence,
  titleCase,
  topCauses,
  trend,
} from '../domain/resume';
import { fr } from '../i18n/fr';
import { buildMonthlyChart, buildDistributionChart } from './chart';
import { el, clear, mustGet } from './dom';
import { errorMessage } from './feedback';
import { niveauChip } from './niveauChip';
import type { ProvenanceBar } from './provenance';
import type { Selection } from './state';

/** What the panel needs from the map to draw/clear the clicked cell's crashes. */
export interface CrashLayer {
  setCrashPoints(collection: GeoJSON.FeatureCollection): void;
  clearCrashPoints(): void;
  clearSelection(): void;
}

const CRASH_LIMIT = 2000; // backend max page size for the points layer
const t = fr.panel;

/** The right-hand detail panel for a clicked cell or cluster. */
export class SidePanel {
  private token = 0;
  private crashFeatures: CrashFeature[] = [];
  private activeSeverity: Severity | null = null;
  /** Run that produced the current Gi* family: its method_version goes in "Détails techniques". */
  private gistarRunId: string | undefined;

  constructor(
    private readonly provenance: ProvenanceBar,
    private readonly windows: WindowCatalog,
    private readonly crashLayer: CrashLayer,
  ) {}

  setGistarRunId(runId: string | undefined): void {
    this.gistarRunId = runId;
  }

  private root(): HTMLElement {
    return mustGet('panel');
  }

  private open(): void {
    this.root().classList.remove('hidden');
  }

  /** Close the panel and clear the cell's crashes + selection from the map. */
  close(): void {
    this.token++; // cancel any in-flight render
    this.root().classList.add('hidden');
    this.crashFeatures = [];
    this.activeSeverity = null;
    this.crashLayer.clearCrashPoints();
    this.crashLayer.clearSelection();
    void this.provenance.reset();
  }

  private header(title: string): HTMLElement {
    const close = el('button', { class: 'panel-close', 'aria-label': t.close }, ['×']);
    close.addEventListener('click', () => this.close());
    return el('div', { class: 'panel-header' }, [el('h2', { text: title }), close]);
  }

  async showCell(cellId: string, sel: Selection): Promise<void> {
    const myToken = ++this.token;
    this.open();
    this.renderSkeleton(sel);

    const range = this.windows.range(sel.window);
    let summary: CellSummaryResponse;
    let crashes: CellCrashesResponse;
    let months: CellMonthsResponse | null = null;
    let method: string;
    try {
      // Build the crash query without undefined keys (exactOptionalPropertyTypes).
      const crashArgs: { cellId: string; from?: string; to?: string; limit: number } = {
        cellId,
        limit: CRASH_LIMIT,
      };
      if (range.from) crashArgs.from = range.from;
      if (range.to) crashArgs.to = endOfMonthIso(range.to);

      const [s, c, m, mv] = await Promise.all([
        cellSummary(cellId, sel.window, sel.variable),
        api.getCellCrashes(crashArgs),
        range.from && range.to
          ? api.getCellMonths({ cellId, from: range.from, to: range.to })
          : Promise.resolve<CellMonthsResponse | null>(null),
        this.provenance.methodVersion(this.gistarRunId),
      ]);
      summary = s;
      crashes = c;
      months = m;
      method = mv;
    } catch (err) {
      if (myToken !== this.token) return;
      clear(this.root());
      this.root().append(
        this.header(t.loadingTitle),
        el('p', { class: 'error-text', text: errorMessage(err) }),
      );
      return;
    }
    if (myToken !== this.token) return;

    // Draw the crashes on the map (all severities first).
    this.crashFeatures = crashes.features;
    this.activeSeverity = null;
    this.drawCrashes();

    this.render(cellId, sel, summary, crashes, months, method);

    // Test seam: let the Playwright smoke confirm the cell panel + crash layer.
    (globalThis as typeof globalThis & { __cityPulseCell?: unknown }).__cityPulseCell = {
      cellId,
      crashesTotal: crashes.total,
      crashesDrawn: this.crashFeatures.length,
      hasGistar: summary.gistar.hasData,
    };

    // Freshness: the panel shows observed crash data (crash_point run).
    if (summary.provenance) {
      await this.provenance.renderFor(fr.about.observed, summary.provenance);
    }
  }

  private renderSkeleton(sel: Selection): void {
    const root = this.root();
    clear(root);
    root.append(
      this.header(t.loadingTitle),
      el('p', { class: 'muted small', text: this.context(sel) }),
      el('p', { class: 'muted', text: fr.app.loading }),
    );
  }

  /** "36 derniers mois (déc. 2023 – nov. 2026) · Accidents mortels" */
  private context(sel: Selection): string {
    return `${windowLabel(sel.window)} (${this.windows.rangeLabel(sel.window)}) · ${variableLabel(sel.variable)}`;
  }

  private render(
    cellId: string,
    sel: Selection,
    summary: CellSummaryResponse,
    crashes: CellCrashesResponse,
    months: CellMonthsResponse | null,
    method: string,
  ): void {
    const root = this.root();
    clear(root);
    const g = summary.gistar;

    // A. Place, level, explanation.
    root.append(
      this.header(placeName(summary)),
      el('p', { class: 'muted small', text: this.context(sel) }),
    );
    if (g.hasData) {
      const n = niveauDanger(g.zScore ?? 0, g.significant === true);
      root.append(
        el('div', { class: 'verdict' }, [
          niveauChip(n, false, true),
          el('p', { class: 'verdict-phrase', text: n.phrase }),
        ]),
      );
    } else {
      root.append(
        el('div', { class: 'no-data' }, [
          el('strong', { text: t.notAnalysedTitle }),
          el('p', { class: 'small', text: t.notAnalysed }),
        ]),
      );
    }

    if (summary.totalCrashes === 0) {
      root.append(
        el('div', { class: 'no-data' }, [
          el('strong', { text: t.noCrashTitle }),
          el('p', { class: 'small', text: t.noCrash }),
        ]),
        this.techDetails(cellId, summary, method),
      );
      return;
    }

    // B. One-sentence summary.
    root.append(el('p', { class: 'resume', text: summarySentence(summary) }));

    // C. Three key figures; who is hit + severity behind a disclosure.
    const v = summary.victims;
    root.append(
      el('h3', { text: t.keyFigures }),
      el('div', { class: 'figures' }, [
        figure(summary.totalCrashes, t.crashes),
        figure(v.injured, t.injured),
        figure(v.killed, t.killed),
      ]),
      el('details', { class: 'who' }, [
        el('summary', { text: t.whoIsHit }),
        el('div', { class: 'figures' }, [
          figure(v.cycInjured, t.cyclists),
          figure(v.pedInjured, t.pedestrians),
          figure(v.motoInjured, t.motorcyclists),
        ]),
      ]),
      el('h3', { text: t.severityTitle }),
      this.severityBar(summary),
      this.severityFilter(crashes.total),
    );

    // D. Comparison with the rest of the city.
    if (g.rank !== null) {
      root.append(
        el('p', { class: 'comparison', text: t.comparison(percentBelow(g.rank, g.totalTests)) }),
      );
    }

    // E. Charts, each titled with its conclusion.
    const peak = peakHour(summary.hourOfDay);
    const day = riskiestDay(summary.weekday);
    root.append(
      el('h3', {
        text: peak === null ? t.hoursAria : t.peakTitle(t.hourRange(peak, (peak + 2) % 24)),
      }),
      buildDistributionChart(summary.hourOfDay, {
        ariaLabel: t.hoursAria,
        labelAt: (i) => (i % 6 === 0 ? t.hourTick(i) : ''),
        describe: (i, n) => t.hourBar(i, n),
      }),
      el('h3', { text: day === null ? t.daysAria : t.dayTitle(fr.weekdays[day] ?? '') }),
      buildDistributionChart(summary.weekday, {
        ariaLabel: t.daysAria,
        labelAt: (i) => WEEKDAY_LABELS[i] ?? '',
        describe: (i, n) => `${fr.weekdays[i] ?? ''} : ${n}`,
      }),
    );
    const variableDef = VARIABLES.find((x) => x.code === sel.variable)!;
    if (months && summary.from && summary.to) {
      const series = denseMonthly(months.months, variableDef.monthKey, summary.from, summary.to);
      root.append(
        el('h3', { text: t.trendTitle(fr.trend[trend(series)]) }),
        el('p', { class: 'muted small', text: t.trendCaption(variableDef.label) }),
        buildMonthlyChart(months.months, variableDef),
      );
    } else {
      root.append(el('p', { class: 'muted small', text: t.noRange }));
    }

    // F. Causes (translated, uninformative values dropped).
    const causes = topCauses(summary.topFactors, summary.totalCrashes);
    if (causes.length > 0) {
      root.append(
        el('h3', { text: t.causesTitle }),
        el(
          'ul',
          { class: 'cause-list' },
          causes.map((c) =>
            el('li', { class: 'cause' }, [
              el('div', { class: 'cause-head' }, [
                el('span', { text: c.label }),
                el('span', { class: 'small muted', text: t.causeShare(c.pct) }),
              ]),
              el('div', { class: 'cause-bar', 'aria-hidden': 'true' }, [
                el('span', { style: `width:${Math.min(100, c.pct)}%` }),
              ]),
            ]),
          ),
        ),
      );
    }

    // G. Streets.
    if (summary.topStreets.length > 0) {
      root.append(
        el('h3', { text: t.streetsTitle }),
        labelCountList(
          summary.topStreets.slice(0, 3).map((x) => ({ ...x, label: titleCase(x.label) })),
        ),
      );
    }

    // H. The statistics, folded away.
    root.append(this.techDetails(cellId, summary, method));
  }

  /** "Détails techniques": the raw Gi* figures, closed by default. */
  private techDetails(cellId: string, summary: CellSummaryResponse, method: string): HTMLElement {
    const g = summary.gistar;
    const x = fr.tech;
    const yesNo = g.significant === null ? '—' : g.significant ? x.yes : x.no;
    return el('details', { class: 'tech' }, [
      el('summary', { text: t.techTitle }),
      el('div', { class: 'stats' }, [
        techRow(x.z, x.zHelp, g.zScore === null ? '—' : formatZScore(g.zScore)),
        techRow(x.p, x.pHelp, g.pValue === null ? '—' : formatPValue(g.pValue)),
        techRow(x.significant(formatNumber(g.alpha, 2)), x.significantHelp, yesNo),
        techRow(x.rank, x.rankHelp, g.rank === null ? '—' : `${g.rank} / ${g.totalTests}`),
        techRow(x.cellId, x.cellIdHelp, cellId),
        techRow(x.method, x.methodHelp, method),
      ]),
    ]);
  }

  /** Stacked severity bar + a legend of the three classes with counts. */
  private severityBar(s: CellSummaryResponse): HTMLElement {
    const counts: Record<Severity, number> = {
      fatal: s.severity.fatal,
      injury: s.severity.injury,
      no_injury: s.severity.noInjury,
    };
    const total = Math.max(1, counts.fatal + counts.injury + counts.no_injury);
    const bar = el('div', { class: 'sev-bar', 'aria-hidden': 'true' });
    for (const sev of SEVERITIES) {
      const pct = (counts[sev] / total) * 100;
      if (pct > 0) {
        bar.append(
          el('span', {
            class: 'sev-seg',
            style: `width:${pct.toFixed(1)}%;background:${SEVERITY_META[sev].color}`,
            title: `${SEVERITY_META[sev].label} : ${counts[sev]}`,
          }),
        );
      }
    }
    const legend = el(
      'div',
      { class: 'sev-legend' },
      SEVERITIES.map((sev) =>
        el('span', { class: 'sev-legend-item' }, [
          el('span', { class: 'sev-dot', style: `background:${SEVERITY_META[sev].color}` }),
          el('span', { class: 'small', text: `${SEVERITY_META[sev].label} (${counts[sev]})` }),
        ]),
      ),
    );
    return el('div', {}, [bar, legend]);
  }

  /** Severity filter chips that re-draw the map points. */
  private severityFilter(totalPoints: number): HTMLElement {
    const wrap = el('div', { class: 'sev-filter' }, [
      el('span', { class: 'small muted', text: t.pointsShown(totalPoints) }),
    ]);
    const chips: { sev: Severity | null; label: string }[] = [
      { sev: null, label: t.all },
      ...SEVERITIES.map((sev) => ({ sev, label: severityLabel(sev) })),
    ];
    for (const { sev, label } of chips) {
      const active = this.activeSeverity === sev;
      const chip = el('button', {
        class: `sev-chip${active ? ' active' : ''}`,
        type: 'button',
        'data-sev': sev ?? 'all',
      });
      if (sev) {
        chip.append(
          el('span', { class: 'sev-dot', style: `background:${SEVERITY_META[sev].color}` }),
        );
      }
      chip.append(document.createTextNode(label));
      chip.addEventListener('click', () => this.filterSeverity(sev));
      wrap.append(chip);
    }
    return wrap;
  }

  private filterSeverity(sev: Severity | null): void {
    this.activeSeverity = sev;
    this.drawCrashes();
    // Re-render only the chip row's active state.
    const wrap = this.root().querySelector('.sev-filter');
    if (wrap) {
      for (const chip of wrap.querySelectorAll<HTMLElement>('.sev-chip')) {
        const chipSev = chip.dataset['sev'] === 'all' ? null : (chip.dataset['sev'] as Severity);
        chip.classList.toggle('active', chipSev === sev);
      }
    }
  }

  private drawCrashes(): void {
    const features =
      this.activeSeverity === null
        ? this.crashFeatures
        : this.crashFeatures.filter((f) => f.properties.severity === this.activeSeverity);
    this.crashLayer.setCrashPoints({
      type: 'FeatureCollection',
      features: features as unknown as GeoJSON.Feature[],
    });
  }

  showCluster(clusterId: string, nCells: number, timeWindow: string, variable: string): void {
    ++this.token;
    this.open();
    this.crashLayer.clearCrashPoints();
    const root = this.root();
    clear(root);
    root.append(
      this.header(t.clusterTitle),
      el('p', { class: 'verdict-phrase', text: t.clusterText }),
      el('div', { class: 'stats' }, [
        row(t.zones, String(nCells)),
        row(t.period, windowLabel(timeWindow as never)),
        row(t.variable, variableLabel(variable as never)),
      ]),
      el('details', { class: 'tech' }, [
        el('summary', { text: t.techTitle }),
        el('div', { class: 'stats' }, [row(t.clusterId, clusterId)]),
      ]),
    );
  }
}

function row(key: string, value: string): HTMLElement {
  return el('div', { class: 'stat-row' }, [
    el('span', { class: 'stat-key', text: key }),
    el('span', { class: 'stat-val', text: value }),
  ]);
}

/** A statistic row with a keyboard-reachable explanation tooltip. */
function techRow(key: string, help: string, value: string): HTMLElement {
  return el('div', { class: 'stat-row' }, [
    el('span', { class: 'stat-key' }, [
      key,
      el('button', { type: 'button', class: 'info-tip', 'aria-label': help, 'data-tip': help }, [
        'i',
      ]),
    ]),
    el('span', { class: 'stat-val', text: value }),
  ]);
}

function figure(value: number, label: string): HTMLElement {
  return el('div', { class: 'figure' }, [
    el('span', { class: 'figure-val', text: String(value) }),
    el('span', { class: 'figure-label small muted', text: label }),
  ]);
}

function labelCountList(items: { label: string; count: number }[]): HTMLElement {
  return el(
    'ul',
    { class: 'lc-list' },
    items.map((it) =>
      el('li', { class: 'lc-row' }, [
        el('span', { class: 'lc-label', text: it.label }),
        el('span', { class: 'lc-count', text: String(it.count) }),
      ]),
    ),
  );
}

/** First-of-month ISO ("2026-12-01") → last day of that month ("2026-12-31"). */
function endOfMonthIso(iso: string): string {
  const [y, m] = iso.split('-').map(Number);
  const last = new Date(y!, m!, 0).getDate();
  return `${iso.slice(0, 8)}${String(last).padStart(2, '0')}`;
}
