import type { TimeWindowCode, VariableCode } from '../api/types';
import type { WindowCatalog } from '../domain/windows';
import { VARIABLES } from '../domain/variables';
import { fr } from '../i18n/fr';
import { el, mustGet } from './dom';
import type { SelectionStore } from './state';

/**
 * Render the time-window + variable selectors and wire them to the store.
 * Window options and the range caption come from the backend `/windows`
 * catalog (labels client-side, dates from the API).
 */
export function mountControls(store: SelectionStore, windows: WindowCatalog): void {
  const root = mustGet('controls');
  const sel = store.get();

  const windowSelect = el('select', { id: 'window-select', 'aria-label': fr.controls.window });
  for (const w of windows.all()) {
    windowSelect.append(
      el(
        'option',
        w.code === sel.window ? { value: w.code, selected: 'selected' } : { value: w.code },
        [`${w.label} · ${w.rangeLabel}`],
      ),
    );
  }

  const rangeCaption = el('span', { id: 'window-range', class: 'range-caption' }, [
    windows.rangeLabel(sel.window),
  ]);

  windowSelect.addEventListener('change', () => {
    const code = windowSelect.value as TimeWindowCode;
    store.set({ window: code });
    rangeCaption.textContent = windows.rangeLabel(code);
  });

  const variableSelect = el('select', {
    id: 'variable-select',
    'aria-label': fr.controls.variable,
  });
  for (const v of VARIABLES) {
    variableSelect.append(
      el(
        'option',
        v.code === sel.variable ? { value: v.code, selected: 'selected' } : { value: v.code },
        [v.label],
      ),
    );
  }
  variableSelect.addEventListener('change', () => {
    store.set({ variable: variableSelect.value as VariableCode });
  });

  root.append(
    el('label', { class: 'control' }, [
      el('span', { text: fr.controls.window }),
      windowSelect,
      rangeCaption,
    ]),
    el('label', { class: 'control' }, [el('span', { text: fr.controls.variable }), variableSelect]),
  );
}
