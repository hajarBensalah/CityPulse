import { api } from '../api/client';
import type {
  CellCrashesResponse,
  CellMonthsResponse,
  CellSummaryResponse,
  CrashFeature,
  MonthEntry,
  Severity,
} from '../api/types';
import { VARIABLES } from '../domain/variables';
import { windowLabel, type WindowCatalog } from '../domain/windows';
import { formatPValue, formatZScore } from '../domain/format';
import { SEVERITIES, SEVERITY_META, severityLabel, WEEKDAY_LABELS } from '../domain/crashes';
import { buildMonthlyChart, buildDistributionChart } from './chart';
import { el, clear, mustGet } from './dom';
import { errorMessage } from './feedback';
import type { ProvenanceBar } from './provenance';
import type { Selection } from './state';

/** What the panel needs from the map to draw/clear the clicked cell's crashes. */
export interface CrashLayer {
  setCrashPoints(collection: GeoJSON.FeatureCollection): void;
  clearCrashPoints(): void;
  clearSelection(): void;
}

const CRASH_LIMIT = 2000; // backend max page size for the points layer

/** The right-hand detail panel for a clicked cell or cluster. */
export class SidePanel {
  private token = 0;
  private crashFeatures: CrashFeature[] = [];
  private activeSeverity: Severity | null = null;

  constructor(
    private readonly provenance: ProvenanceBar,
    private readonly windows: WindowCatalog,
    private readonly crashLayer: CrashLayer,
  ) {}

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
    const close = el('button', { class: 'panel-close', 'aria-label': 'Fermer' }, ['×']);
    close.addEventListener('click', () => this.close());
    return el('div', { class: 'panel-header' }, [el('h2', { text: title }), close]);
  }

  async showCell(cellId: string, sel: Selection): Promise<void> {
    const myToken = ++this.token;
    this.open();
    this.renderSkeleton(cellId, sel);

    const range = this.windows.range(sel.window);
    let summary: CellSummaryResponse;
    let crashes: CellCrashesResponse;
    let months: CellMonthsResponse | null = null;
    try {
      // Build the crash query without undefined keys (exactOptionalPropertyTypes).
      const crashArgs: { cellId: string; from?: string; to?: string; limit: number } = {
        cellId,
        limit: CRASH_LIMIT,
      };
      if (range.from) crashArgs.from = range.from;
      if (range.to) crashArgs.to = endOfMonthIso(range.to);

      const [s, c, m] = await Promise.all([
        api.getCellSummary({ cellId, window: sel.window, variable: sel.variable }),
        api.getCellCrashes(crashArgs),
        range.from && range.to
          ? api.getCellMonths({ cellId, from: range.from, to: range.to })
          : Promise.resolve<CellMonthsResponse | null>(null),
      ]);
      summary = s;
      crashes = c;
      months = m;
    } catch (err) {
      if (myToken !== this.token) return;
      clear(this.root());
      this.root().append(
        this.header('Cellule H3'),
        el('p', { class: 'error-text', text: errorMessage(err) }),
      );
      return;
    }
    if (myToken !== this.token) return;

    // Draw the crashes on the map (all severities first).
    this.crashFeatures = crashes.features;
    this.activeSeverity = null;
    this.drawCrashes();

    this.render(cellId, sel, summary, crashes, months);

    // Test seam: let the Playwright smoke confirm the cell panel + crash layer.
    (globalThis as typeof globalThis & { __cityPulseCell?: unknown }).__cityPulseCell = {
      cellId,
      crashesTotal: crashes.total,
      crashesDrawn: this.crashFeatures.length,
      hasGistar: summary.gistar.hasData,
    };

    // Freshness: the panel shows observed crash data (crash_point run).
    if (summary.provenance) {
      await this.provenance.renderFor('OBSERVÉ', summary.provenance);
    }
  }

  private renderSkeleton(cellId: string, sel: Selection): void {
    const root = this.root();
    clear(root);
    root.append(
      this.header('Cellule H3'),
      el('p', { class: 'cell-id', text: cellId }),
      el('p', {
        class: 'muted small',
        text: `${windowLabel(sel.window)} · ${this.variableLabel(sel)}`,
      }),
      el('p', { class: 'muted', text: 'Chargement…' }),
    );
  }

  private variableLabel(sel: Selection): string {
    return VARIABLES.find((v) => v.code === sel.variable)?.label ?? sel.variable;
  }

  private render(
    cellId: string,
    sel: Selection,
    summary: CellSummaryResponse,
    crashes: CellCrashesResponse,
    months: CellMonthsResponse | null,
  ): void {
    const root = this.root();
    clear(root);

    const place = summary.ntaName
      ? `${summary.ntaName}${summary.borough ? ` · ${titleCase(summary.borough)}` : ''}`
      : (summary.borough ?? 'Hors quartier (NTA)');

    root.append(
      this.header(place),
      el('p', { class: 'cell-id', text: cellId }),
      el('p', {
        class: 'muted small',
        text: `${windowLabel(sel.window)} (${this.windows.rangeLabel(sel.window)}) · ${this.variableLabel(sel)}`,
      }),
      this.gistarBlock(summary),
    );

    if (summary.totalCrashes === 0) {
      root.append(
        el('div', { class: 'no-data' }, [
          el('strong', { text: 'Aucun accident localisé' }),
          el('p', {
            class: 'small',
            text: 'Aucun accident géolocalisé dans cette cellule pour la fenêtre choisie. Les accidents sans coordonnées valides ne sont pas affichés.',
          }),
        ]),
      );
      return;
    }

    root.append(
      el('h3', { text: 'Chiffres clés' }),
      this.keyFigures(summary),
      el('h3', { text: 'Gravité' }),
      this.severityBar(summary),
      this.severityFilter(crashes.total),
      el('h3', { text: 'Heure de la journée' }),
      buildDistributionChart(summary.hourOfDay, {
        ariaLabel: 'Accidents par heure de la journée',
        labelAt: (i) => (i % 6 === 0 ? `${i}h` : ''),
        describe: (i, v) => `${String(i).padStart(2, '0')} h : ${v}`,
      }),
      el('h3', { text: 'Jour de la semaine' }),
      buildDistributionChart(summary.weekday, {
        ariaLabel: 'Accidents par jour de la semaine',
        labelAt: (i) => WEEKDAY_LABELS[i] ?? '',
        describe: (i, v) => `${WEEKDAY_LABELS[i] ?? ''} : ${v}`,
      }),
    );

    if (summary.topFactors.length > 0) {
      root.append(el('h3', { text: 'Principaux facteurs' }), labelCountList(summary.topFactors));
    }
    if (summary.topStreets.length > 0) {
      root.append(el('h3', { text: 'Principales rues' }), labelCountList(summary.topStreets));
    }

    root.append(el('h3', { text: 'Tendance mensuelle (observée)' }));
    if (months) {
      const variableDef = VARIABLES.find((v) => v.code === sel.variable)!;
      const entries: MonthEntry[] = months.months;
      root.append(buildMonthlyChart(entries, variableDef));
    } else {
      root.append(
        el('p', { class: 'muted small', text: 'Plage de dates indisponible pour cette fenêtre.' }),
      );
    }
  }

  /** Gi* standing with a plain-language French sentence. */
  private gistarBlock(summary: CellSummaryResponse): HTMLElement {
    const g = summary.gistar;
    if (!g.hasData) {
      return el('div', { class: 'no-data' }, [
        el('strong', { text: 'Hors univers d’analyse Gi*' }),
        el('p', {
          class: 'small',
          text: 'Cette cellule n’a pas été évaluée par Gi* pour cette fenêtre et cette variable (aucun quartier rattaché ni accident).',
        }),
      ]);
    }
    const hot = g.hotspot === true;
    const coldSignificant = g.significant === true && (g.zScore ?? 0) < 0;
    let sentence: string;
    let tagClass: string;
    let tagText: string;
    if (hot) {
      sentence = 'Zone significativement plus accidentogène que ses voisines.';
      tagClass = 'tag hot';
      tagText = 'POINT CHAUD';
    } else if (coldSignificant) {
      sentence = 'Zone significativement plus sûre que ses voisines (point froid).';
      tagClass = 'tag cold';
      tagText = 'POINT FROID';
    } else {
      sentence = 'Pas de concentration significative par rapport aux cellules voisines.';
      tagClass = 'tag cold';
      tagText = 'non significatif';
    }
    return el('div', { class: 'gistar-block' }, [
      el('div', { class: 'stat-row' }, [
        el('span', { class: 'stat-key', text: 'Statut Gi*' }),
        el('span', { class: tagClass, text: tagText }),
      ]),
      el('p', { class: 'gistar-sentence small', text: sentence }),
      el('div', { class: 'stats' }, [
        row('Score Gi* (z)', g.zScore === null ? '—' : formatZScore(g.zScore)),
        row('p-value (brute)', g.pValue === null ? '—' : formatPValue(g.pValue)),
        row(
          'Significatif (BH)',
          g.significant === null
            ? '—'
            : g.significant
              ? `oui (α=${g.alpha})`
              : `non (α=${g.alpha})`,
        ),
        row('Rang', g.rank === null ? '—' : `${g.rank} / ${g.totalTests}`),
      ]),
    ]);
  }

  private keyFigures(s: CellSummaryResponse): HTMLElement {
    return el('div', { class: 'figures' }, [
      figure(String(s.totalCrashes), 'accidents'),
      figure(String(s.victims.killed), 'tués'),
      figure(String(s.victims.injured), 'blessés'),
      figure(String(s.victims.cycInjured), 'cyclistes'),
      figure(String(s.victims.pedInjured), 'piétons'),
      figure(String(s.victims.motoInjured), 'motards'),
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
      el('span', { class: 'small muted', text: `Points affichés (${totalPoints}) :` }),
    ]);
    const chips: { sev: Severity | null; label: string }[] = [
      { sev: null, label: 'Tous' },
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
      this.header('Cluster de points chauds'),
      el('p', { class: 'cell-id', text: clusterId }),
      el('div', { class: 'stats' }, [
        row('Cellules', String(nCells)),
        row('Fenêtre', windowLabel(timeWindow as never)),
        row('Variable', VARIABLES.find((v) => v.code === variable)?.label ?? variable),
      ]),
      el('p', {
        class: 'muted small',
        text: 'Un cluster regroupe des cellules « point chaud » contiguës (composantes connexes des cellules significatives à z positif).',
      }),
    );
  }
}

function row(key: string, value: string): HTMLElement {
  return el('div', { class: 'stat-row' }, [
    el('span', { class: 'stat-key', text: key }),
    el('span', { class: 'stat-val', text: value }),
  ]);
}

function figure(value: string, label: string): HTMLElement {
  return el('div', { class: 'figure' }, [
    el('span', { class: 'figure-val', text: value }),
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

/** "BROOKLYN" → "Brooklyn". Keeps it simple for display. */
function titleCase(s: string): string {
  return s.charAt(0) + s.slice(1).toLowerCase();
}

/** First-of-month ISO ("2026-12-01") → last day of that month ("2026-12-31"). */
function endOfMonthIso(iso: string): string {
  const [y, m] = iso.split('-').map(Number);
  const last = new Date(y!, m!, 0).getDate();
  return `${iso.slice(0, 8)}${String(last).padStart(2, '0')}`;
}
