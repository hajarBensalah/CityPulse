import { Z_COLOR_STOPS } from '../domain/gistar';
import { SEVERITIES, SEVERITY_META } from '../domain/crashes';
import { el, mustGet } from './dom';

/**
 * A map legend explaining the diverging z-score fill and the hotspot / faded
 * encoding. Built once and pinned to the bottom-left of the map container.
 */
export function buildLegend(container: string): void {
  const host = mustGet(container);

  const swatches = el('div', { class: 'legend-ramp' });
  for (const stop of Z_COLOR_STOPS) {
    swatches.append(el('span', { class: 'legend-chip', style: `background:${stop.color}` }));
  }

  const scale = el('div', { class: 'legend-scale' }, [
    el('span', { text: 'froid · z<0' }),
    el('span', { text: '0' }),
    el('span', { text: 'chaud · z>0' }),
  ]);

  const keys = el('div', { class: 'legend-keys' }, [
    el('div', { class: 'legend-key' }, [
      el('span', { class: 'legend-outline hot' }),
      el('span', { text: 'point chaud (significatif, z>0)' }),
    ]),
    el('div', { class: 'legend-key' }, [
      el('span', { class: 'legend-outline faded' }),
      el('span', { text: 'non significatif (atténué)' }),
    ]),
    el('div', { class: 'legend-key' }, [
      el('span', { class: 'legend-outline cluster' }),
      el('span', { text: 'cluster de points chauds' }),
    ]),
  ]);

  // Crash points (shown when a cell is selected), coloured by severity.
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

  host.append(
    el('div', { class: 'map-legend', 'aria-label': 'Légende' }, [
      el('div', { class: 'legend-title', text: 'Score Gi* (z)' }),
      swatches,
      scale,
      keys,
      el('div', { class: 'legend-title', text: 'Accidents (cellule sélectionnée)' }),
      crashKeys,
    ]),
  );
}
