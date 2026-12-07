/**
 * The one danger-level rule shared by the map, the ranking, the side panel and
 * the hover tooltip. Pure: no DOM, no network.
 */
import { fr } from '../i18n/fr';

export type NiveauCode = 'tres_dangereuse' | 'a_risque' | 'normale' | 'plus_sure';

export interface Niveau {
  code: NiveauCode;
  label: string;
  phrase: string;
  /** Fill colour (map, chip background). */
  color: string;
  /** Text colour on `color`, chosen for WCAG AA contrast. */
  textColor: string;
  /** Shape cue so the level never relies on colour alone. */
  icon: string;
  /** Dangerous = the backend's "hotspot" (significant ∧ z > 0). */
  dangerous: boolean;
}

const STYLE: Record<NiveauCode, Pick<Niveau, 'color' | 'textColor' | 'icon' | 'dangerous'>> = {
  tres_dangereuse: { color: '#a50026', textColor: '#ffffff', icon: '▲▲', dangerous: true },
  a_risque: { color: '#f46d43', textColor: '#1f2937', icon: '▲', dangerous: true },
  normale: { color: '#e7e0cf', textColor: '#1f2937', icon: '●', dangerous: false },
  plus_sure: { color: '#2166ac', textColor: '#ffffff', icon: '▼', dangerous: false },
};

/** Display order (legend), most dangerous first. */
export const NIVEAU_CODES: readonly NiveauCode[] = [
  'tres_dangereuse',
  'a_risque',
  'normale',
  'plus_sure',
];

export function niveauFromCode(code: NiveauCode): Niveau {
  return { code, ...fr.levels[code], ...STYLE[code] };
}

export function niveauDanger(z: number, significatif: boolean): Niveau {
  if (!significatif || z === 0) return niveauFromCode('normale');
  if (z >= 3) return niveauFromCode('tres_dangereuse');
  return niveauFromCode(z > 0 ? 'a_risque' : 'plus_sure');
}
