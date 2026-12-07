import { NIVEAU_CODES, niveauFromCode } from '../domain/niveau';
import { SEVERITIES, SEVERITY_META } from '../domain/crashes';
import { fr } from '../i18n/fr';
import { el, mustGet } from './dom';
import { niveauChip } from './niveauChip';

/**
 * Map legend: the four danger levels (same colour + icon as everywhere else),
 * the cluster outline, and the crash-point severities. Pinned bottom-left.
 */
export function buildLegend(container: string): void {
  const levels = el(
    'div',
    { class: 'legend-keys' },
    NIVEAU_CODES.map((code) => {
      const n = niveauFromCode(code);
      const chip = niveauChip(n, true);
      chip.setAttribute('aria-hidden', 'true'); // the label text follows
      return el('div', { class: 'legend-key' }, [chip, el('span', { text: n.label })]);
    }),
  );
  levels.append(
    el('div', { class: 'legend-key' }, [
      el('span', { class: 'legend-outline cluster' }),
      el('span', { text: fr.map.cluster }),
    ]),
  );

  const crashKeys = el(
    'div',
    { class: 'legend-keys' },
    SEVERITIES.map((sev) =>
      el('div', { class: 'legend-key' }, [
        el('span', { class: 'legend-dot', style: `background:${SEVERITY_META[sev].color}` }),
        el('span', { text: SEVERITY_META[sev].label }),
      ]),
    ),
  );

  mustGet(container).append(
    el('div', { class: 'map-legend', role: 'group', 'aria-label': fr.map.legendTitle }, [
      el('div', { class: 'legend-title', text: fr.map.legendTitle }),
      levels,
      el('div', { class: 'legend-title', text: fr.map.crashesTitle }),
      crashKeys,
    ]),
  );
}
