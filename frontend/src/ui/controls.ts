import type { TimeWindowCode, VariableCode } from '../api/types';
import { WINDOWS } from '../domain/windows';
import { VARIABLES } from '../domain/variables';
import { el, mustGet } from './dom';
import type { SelectionStore } from './state';

/** Render the time-window + variable selectors and wire them to the store. */
export function mountControls(store: SelectionStore): void {
  const root = mustGet('controls');
  const sel = store.get();

  const windowSelect = el('select', { id: 'window-select', 'aria-label': 'Fenêtre temporelle' });
  for (const w of WINDOWS) {
    windowSelect.append(
      el(
        'option',
        w.code === sel.window ? { value: w.code, selected: 'selected' } : { value: w.code },
        [w.label],
      ),
    );
  }
  windowSelect.addEventListener('change', () => {
    store.set({ window: windowSelect.value as TimeWindowCode });
  });

  const variableSelect = el('select', { id: 'variable-select', 'aria-label': 'Variable' });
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
    el('label', { class: 'control' }, [el('span', { text: 'Fenêtre' }), windowSelect]),
    el('label', { class: 'control' }, [el('span', { text: 'Variable' }), variableSelect]),
  );
}
