import type { GistarCell } from '../api/types';
import { isHotspot } from '../domain/gistar';
import { formatZScore } from '../domain/format';
import { el, clear, mustGet } from './dom';

const PAGE_SIZE = 20;

/**
 * Ranking list of the top hotspot cells for the current family. Fed from the
 * same /gistar response the map uses (already capped at the backend page-size
 * limit of 500), paginated client-side. Clicking a row flies to the cell.
 */
export class RankingList {
  private cells: GistarCell[] = [];
  private page = 0;
  private hotspotsOnly = true;

  constructor(private readonly onSelect: (cellId: string) => void) {}

  setCells(cells: GistarCell[], totalTests: number): void {
    this.cells = cells;
    this.page = 0;
    this.render(totalTests);
  }

  setLoading(): void {
    const root = mustGet('ranking');
    clear(root);
    root.append(el('h2', { text: 'Classement' }), el('p', { class: 'muted', text: 'Chargement…' }));
  }

  setError(message: string): void {
    const root = mustGet('ranking');
    clear(root);
    root.append(el('h2', { text: 'Classement' }), el('p', { class: 'error-text', text: message }));
  }

  private filtered(): GistarCell[] {
    return this.hotspotsOnly ? this.cells.filter((c) => isHotspot(c)) : this.cells;
  }

  private render(totalTests: number): void {
    const root = mustGet('ranking');
    clear(root);
    root.append(el('h2', { text: 'Classement' }));

    const toggle = el('label', { class: 'rank-toggle' }, [
      (() => {
        const cb = el('input', { type: 'checkbox' });
        if (this.hotspotsOnly) cb.setAttribute('checked', 'checked');
        cb.addEventListener('change', () => {
          this.hotspotsOnly = cb.checked;
          this.page = 0;
          this.render(totalTests);
        });
        return cb;
      })(),
      el('span', { text: 'Points chauds seulement' }),
    ]);
    root.append(toggle);

    const rows = this.filtered();
    root.append(
      el('p', { class: 'muted small' }, [
        `${rows.length} cellule(s) · famille de ${totalTests} test(s)`,
      ]),
    );

    if (rows.length === 0) {
      root.append(el('p', { class: 'muted', text: 'Aucune cellule à afficher.' }));
      return;
    }

    const start = this.page * PAGE_SIZE;
    const pageRows = rows.slice(start, start + PAGE_SIZE);
    const list = el('ol', { class: 'rank-list', start: String(start + 1) });
    for (const c of pageRows) {
      const item = el('li', { class: 'rank-row' + (isHotspot(c) ? ' is-hotspot' : '') });
      item.append(
        el('span', { class: 'rank-num', text: `#${c.rank}` }),
        el('span', { class: 'rank-cell', title: c.cellId, text: c.cellId }),
        el('span', { class: 'rank-z', text: formatZScore(c.zScore) }),
        el('span', {
          class: 'rank-sig ' + (c.significant ? 'yes' : 'no'),
          text: c.significant ? 'sig.' : 'n.s.',
        }),
      );
      item.addEventListener('click', () => this.onSelect(c.cellId));
      list.append(item);
    }
    root.append(list);

    this.renderPager(rows.length, totalTests);
  }

  private renderPager(total: number, totalTests: number): void {
    const root = mustGet('ranking');
    const pages = Math.ceil(total / PAGE_SIZE);
    if (pages <= 1) return;
    const pager = el('div', { class: 'pager' });
    const prev = el('button', this.page === 0 ? { disabled: 'true' } : {}, ['‹ Préc.']);
    const next = el('button', this.page >= pages - 1 ? { disabled: 'true' } : {}, ['Suiv. ›']);
    prev.addEventListener('click', () => {
      if (this.page > 0) {
        this.page--;
        this.render(totalTests);
      }
    });
    next.addEventListener('click', () => {
      if (this.page < pages - 1) {
        this.page++;
        this.render(totalTests);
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
