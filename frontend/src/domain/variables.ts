import type { VariableCode } from '../api/types';

/** The four outcome variables, with French labels for the UI. */
export interface VariableDef {
  code: VariableCode;
  label: string;
  /** Key of the matching count on a MonthEntry, for the monthly chart. */
  monthKey: 'nFatal' | 'nInjury' | 'nNoInjury' | 'nCyclistHurt';
}

export const VARIABLES: readonly VariableDef[] = [
  { code: 'n_fatal', label: 'Accidents mortels', monthKey: 'nFatal' },
  { code: 'n_injury', label: 'Avec blessés', monthKey: 'nInjury' },
  { code: 'n_no_injury', label: 'Sans blessé', monthKey: 'nNoInjury' },
  { code: 'n_cyclist_hurt', label: 'Cyclistes blessés', monthKey: 'nCyclistHurt' },
];

export const DEFAULT_VARIABLE: VariableCode = 'n_fatal';

export function variableLabel(code: VariableCode): string {
  return VARIABLES.find((v) => v.code === code)?.label ?? code;
}
