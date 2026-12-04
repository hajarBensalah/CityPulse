import { api } from '../api/client';
import type { CellGistarResponse, CellMonthsResponse } from '../api/types';
import { variableLabel, VARIABLES } from '../domain/variables';
import { windowLabel, type WindowCatalog } from '../domain/windows';
import { formatPValue, formatZScore, natureLabel } from '../domain/format';
import type { MonthEntry } from '../api/types';
import { buildMonthlyChart } from './chart';
import { el, clear, mustGet } from './dom';
import { errorMessage } from './feedback';
import type { ProvenanceBar } from './provenance';
import type { Selection } from './state';

/** The right-hand detail panel for a clicked cell or cluster. */
export class SidePanel {
  private token = 0;

  constructor(
    private readonly provenance: ProvenanceBar,
    private readonly windows: WindowCatalog,
  ) {}

  private root(): HTMLElement {
    return mustGet('panel');
  }

  private open(): void {
    this.root().classList.remove('hidden');
  }

  close(): void {
    this.root().classList.add('hidden');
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
    const root = this.root();
    clear(root);
    root.append(
      this.header('Cellule H3'),
      el('p', { class: 'cell-id', text: cellId }),
      el('p', {
        class: 'muted small',
        text: `${windowLabel(sel.window)} · ${variableLabel(sel.variable)}`,
      }),
      el('p', { class: 'muted', text: 'Chargement…' }),
    );

    // Monthly counts are bounded by the backend-resolved window range. When the
    // range is unresolved (last36m before a completeness run) we skip the chart.
    const range = this.windows.range(sel.window);
    let gistar: CellGistarResponse;
    let months: CellMonthsResponse | null = null;
    try {
      const gistarP = api.getCellGistar({ cellId, window: sel.window, variable: sel.variable });
      const monthsP =
        range.from && range.to
          ? api.getCellMonths({ cellId, from: range.from, to: range.to })
          : Promise.resolve<CellMonthsResponse | null>(null);
      [gistar, months] = await Promise.all([gistarP, monthsP]);
    } catch (err) {
      if (myToken !== this.token) return;
      clear(root);
      root.append(
        this.header('Cellule H3'),
        el('p', { class: 'error-text', text: errorMessage(err) }),
      );
      return;
    }
    if (myToken !== this.token) return;

    clear(root);
    root.append(this.header('Cellule H3'), el('p', { class: 'cell-id', text: cellId }));

    const variableDef = VARIABLES.find((v) => v.code === sel.variable)!;
    root.append(
      el('p', {
        class: 'muted small',
        text: `${windowLabel(sel.window)} (${this.windows.rangeLabel(sel.window)}) · ${variableDef.label}`,
      }),
    );

    if (!gistar.hasData) {
      root.append(
        el('div', { class: 'no-data' }, [
          el('strong', { text: 'Hors univers d’analyse' }),
          el('p', {
            class: 'small',
            text:
              'Cette cellule existe dans la grille mais n’a pas été évaluée par Gi* pour cette ' +
              'fenêtre et cette variable (aucun quartier rattaché ni accident).',
          }),
        ]),
      );
    } else {
      root.append(this.statsBlock(gistar));
    }

    root.append(el('h3', { text: 'Comptes mensuels (observés)' }));
    if (months) {
      const monthEntries: MonthEntry[] = months.months;
      root.append(buildMonthlyChart(monthEntries, variableDef));
    } else {
      root.append(
        el('p', { class: 'muted small', text: 'Plage de dates indisponible pour cette fenêtre.' }),
      );
    }

    // Provenance: Gi* is a CALCULATED result; fall back to the months (OBSERVED)
    // provenance when the cell is outside the Gi* universe.
    if (gistar.hasData && gistar.provenance) {
      await this.provenance.renderFor(natureLabel('CALCULATED'), gistar.provenance);
    } else if (months?.provenance) {
      await this.provenance.renderFor(natureLabel(months.nature), months.provenance);
    }
  }

  private statsBlock(g: CellGistarResponse): HTMLElement {
    const hotspotTag = g.hotspot
      ? el('span', { class: 'tag hot', text: 'POINT CHAUD' })
      : el('span', { class: 'tag cold', text: 'non significatif' });
    return el('div', { class: 'stats' }, [
      row('Score Gi* (z)', g.zScore === null ? '—' : formatZScore(g.zScore)),
      row('p-value (brute)', g.pValue === null ? '—' : formatPValue(g.pValue)),
      row(
        'Significatif (BH)',
        g.significant === null ? '—' : g.significant ? `oui (α=${g.alpha})` : `non (α=${g.alpha})`,
      ),
      row('Rang', g.rank === null ? '—' : `${g.rank} / ${g.totalTests}`),
      el('div', { class: 'stat-row' }, [
        el('span', { class: 'stat-key', text: 'Classement' }),
        hotspotTag,
      ]),
    ]);
  }

  showCluster(clusterId: string, nCells: number, timeWindow: string, variable: string): void {
    ++this.token;
    this.open();
    const root = this.root();
    clear(root);
    root.append(
      this.header('Cluster de points chauds'),
      el('p', { class: 'cell-id', text: clusterId }),
      el('div', { class: 'stats' }, [
        row('Cellules', String(nCells)),
        row('Fenêtre', windowLabel(timeWindow as never)),
        row('Variable', variableLabel(variable as never)),
      ]),
      el('p', {
        class: 'muted small',
        text:
          'Un cluster regroupe des cellules « point chaud » contiguës (composantes connexes ' +
          'des cellules significatives à z positif).',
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
