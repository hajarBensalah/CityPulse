import type { Niveau } from '../domain/niveau';
import { el } from './dom';

/**
 * The level badge: colour + icon (+ label unless `iconOnly`), so the level
 * never relies on colour alone. An icon-only chip still carries its label for
 * screen readers.
 */
export function niveauChip(n: Niveau, iconOnly = false, large = false): HTMLElement {
  const attrs: Record<string, string> = {
    class: `niveau-chip${iconOnly ? ' icon-only' : ''}${large ? ' large' : ''}`,
    style: `background:${n.color};color:${n.textColor}`,
  };
  if (iconOnly) {
    attrs['role'] = 'img';
    attrs['aria-label'] = n.label;
    attrs['title'] = n.label;
  }
  const chip = el('span', attrs, [el('span', { 'aria-hidden': 'true', text: n.icon })]);
  if (!iconOnly) chip.append(el('span', { text: n.label }));
  return chip;
}
