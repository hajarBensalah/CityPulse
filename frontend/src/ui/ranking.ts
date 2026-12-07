import type { CellSummaryResponse, GistarCell } from '../api/types';
import { niveauDanger } from '../domain/niveau';
import { placeName } from '../domain/resume';
import { fr } from '../i18n/fr';
import { el, clear, mustGet } from './dom';
import { niveauChip } from './niveauChip';

const PAGE_SIZE = 20;
const t = fr.ranking;

/**
 * Ranking list of the most dangerous zones for the current family. Fed from the
 * same /gistar response the map uses (already capped at the backend page-size
 * limit of 500), paginated client-side. Each visible row lazily loads its cell
 * summary for the place name and counts. Clicking a row flies to the cell.
 */
export class RankingList {
  private cells: GistarCell[] = [];
  private page = 0;
  private dangerousOnly = true;
  private dangerousTotal = 0;

  constructor(
    private readonly onSelect: (cellId: string) => void,
    private readonly summaryOf: (cellId: string) => Promise<CellSummaryResponse>,
  ) {}

  /** `dangerousTotal` comes from the full layer: the ranked list is capped at 500. */
  setCells(cells: GistarCell[], dangerousTotal: number): void {
    this.cells = cells;
    this.dangerousTotal = dangerousTotal;
    this.page = 0;
    this.render();
  }

  setLoading(): void {
    const root = mustGet('ranking');
    clear(root);
    root.append(el('h2', { text: t.title }), el('p', { class: 'muted', text: fr.app.loading }));
  }

  setError(message: string): void {
    const root = mustGet('ranking');
    clear(root);
    root.append(el('h2', { text: t.title }), el('p', { class: 'error-text', text: message }));
  }

  private filtered(): GistarCell[] {
    return this.dangerousOnly
      ? this.cells.filter((c) => niveauDanger(c.zScore, c.significant).dangerous)
      : this.cells;
  }

  private render(): void {
    const root = mustGet('ranking');
    clear(root);
    root.append(el('h2', { text: t.title }));

    const cb = el('input', { type: 'checkbox' });
    cb.checked = this.dangerousOnly;
    cb.addEventListener('change', () => {
      this.dangerousOnly = cb.checked;
      this.page = 0;
      this.render();
    });
    root.append(
      el('label', { class: 'rank-toggle' }, [cb, el('span', { text: t.onlyDangerous })]),
      el('p', { class: 'muted small', text: t.countAtRisk(this.dangerousTotal) }),
    );

    const rows = this.filtered();
    if (rows.length === 0) {
      root.append(el('p', { class: 'muted', text: t.empty }));
      return;
    }

    const start = this.page * PAGE_SIZE;
    const list = el('ol', { class: 'rank-list', start: String(start + 1) });
    for (const c of rows.slice(start, start + PAGE_SIZE)) list.append(this.row(c));
    root.append(list);

    this.renderPager(rows.length);
  }

  private row(c: GistarCell): HTMLElement {
    const name = el('span', { class: 'rank-name', text: t.unknownPlace });
    const counts = el('span', { class: 'rank-counts small muted', text: '' });
    const button = el('button', { type: 'button', class: 'rank-row' }, [
      el('span', { class: 'rank-num', text: `${c.rank}` }),
      niveauChip(niveauDanger(c.zScore, c.significant), true),
      el('span', { class: 'rank-text' }, [name, counts]),
    ]);
    button.addEventListener('click', () => this.onSelect(c.cellId));
    this.summaryOf(c.cellId).then(
      (s) => {
        name.textContent = placeName(s);
        const parts = [fr.counts.crashes(s.totalCrashes)];
        if (s.victims.killed > 0) parts.push(fr.counts.deaths(s.victims.killed));
        counts.textContent = parts.join(' · ');
      },
      () => {
        name.textContent = t.placeUnavailable;
      },
    );
    return el('li', {}, [button]);
  }

  private renderPager(total: number): void {
    const root = mustGet('ranking');
    const pages = Math.ceil(total / PAGE_SIZE);
    if (pages <= 1) return;
    const pager = el('div', { class: 'pager' });
    const prev = el('button', this.page === 0 ? { disabled: 'true' } : {}, [t.prev]);
    const next = el('button', this.page >= pages - 1 ? { disabled: 'true' } : {}, [t.next]);
    prev.addEventListener('click', () => {
      if (this.page > 0) {
        this.page--;
        this.render();
      }
    });
    next.addEventListener('click', () => {
      if (this.page < pages - 1) {
        this.page++;
        this.render();
      }
    });
    pager.append(
      prev,
      el('span', { class: 'pager-info', text: `${this.page + 1}/${pages}` }),
      next,
    );
    root.append(pager);
  }
}
