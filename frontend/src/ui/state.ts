import type { TimeWindowCode, VariableCode } from '../api/types';
import { DEFAULT_WINDOW } from '../domain/windows';
import { DEFAULT_VARIABLE } from '../domain/variables';

/** The user-driven selection that decides which layers load. */
export interface Selection {
  window: TimeWindowCode;
  variable: VariableCode;
}

type Listener = (sel: Selection) => void;

/**
 * Minimal observable selection store. The map, ranking and provenance panels
 * subscribe; the controls mutate. Kept deliberately tiny — no framework.
 */
export class SelectionStore {
  private sel: Selection = { window: DEFAULT_WINDOW, variable: DEFAULT_VARIABLE };
  private readonly listeners = new Set<Listener>();

  get(): Selection {
    return { ...this.sel };
  }

  set(partial: Partial<Selection>): void {
    const next = { ...this.sel, ...partial };
    if (next.window === this.sel.window && next.variable === this.sel.variable) return;
    this.sel = next;
    for (const l of this.listeners) l(this.get());
  }

  subscribe(listener: Listener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }
}
