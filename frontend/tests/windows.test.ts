import { describe, expect, it } from 'vitest';
import { WindowCatalog, windowLabel, WINDOW_CODES, DEFAULT_WINDOW } from '../src/domain/windows';

// Shape returned by GET /api/v1/hotspots/windows (contract v1.2 G2).
const API_WINDOWS = [
  { code: 'last36m', from: '2023-12-01', to: '2026-11-01' },
  { code: '2023', from: '2023-01-01', to: '2023-12-01' },
  { code: '2024', from: '2024-01-01', to: '2024-12-01' },
  { code: '2025', from: '2025-01-01', to: '2025-12-01' },
  { code: '2026', from: '2026-01-01', to: '2026-12-01' },
];

describe('windowLabel', () => {
  it('gives a French label per code', () => {
    expect(windowLabel('last36m')).toBe('36 derniers mois');
    expect(windowLabel('2024')).toBe('Année 2024');
  });
  it('covers every contract code and a sane default', () => {
    expect(WINDOW_CODES).toHaveLength(5);
    expect(WINDOW_CODES).toContain(DEFAULT_WINDOW);
  });
});

describe('WindowCatalog', () => {
  const cat = new WindowCatalog(API_WINDOWS);

  it('exposes the backend range for a code', () => {
    expect(cat.range('last36m')).toEqual({ from: '2023-12-01', to: '2026-11-01' });
    expect(cat.range('2024')).toEqual({ from: '2024-01-01', to: '2024-12-01' });
  });

  it('formats the range label with French months', () => {
    expect(cat.rangeLabel('last36m')).toBe('déc. 2023 – nov. 2026');
    expect(cat.rangeLabel('2023')).toBe('janv. 2023 – déc. 2023');
  });

  it('lists all five windows in contract order', () => {
    const codes = cat.all().map((w) => w.code);
    expect(codes).toEqual(['last36m', '2023', '2024', '2025', '2026']);
  });

  it('handles an unresolved last36m (null from/to)', () => {
    const partial = new WindowCatalog([{ code: 'last36m', from: null, to: null }]);
    expect(partial.range('last36m')).toEqual({ from: null, to: null });
    expect(partial.rangeLabel('last36m')).toBe('plage indisponible');
  });

  it('falls back when the catalog is empty (API failure)', () => {
    const empty = new WindowCatalog([]);
    expect(empty.rangeLabel('2026')).toBe('plage indisponible');
    expect(empty.all()).toHaveLength(5); // still lists the codes with labels
  });

  it('ignores unknown codes from the API', () => {
    const cat2 = new WindowCatalog([{ code: '2099', from: '2099-01-01', to: '2099-12-01' }]);
    expect(cat2.range('2026')).toEqual({ from: null, to: null });
  });
});
