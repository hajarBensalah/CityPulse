import { describe, expect, it } from 'vitest';
import type { GistarCell } from '../src/api/types';
import {
  cellPolygon,
  isHotspot,
  toFeature,
  toFeatureCollection,
  zColorStepExpression,
  zScoreColor,
  Z_COLOR_STOPS,
} from '../src/domain/gistar';

const CELL = '892a100d67bffff'; // real NYC res-9 cell from the contract

function cell(overrides: Partial<GistarCell> = {}): GistarCell {
  return {
    cellId: CELL,
    borough: 'BROOKLYN',
    zScore: 3.6,
    pValue: 0.000318,
    significant: true,
    rank: 1,
    ...overrides,
  };
}

describe('isHotspot', () => {
  it('is true only for significant cells with a positive z-score', () => {
    expect(isHotspot({ significant: true, zScore: 3.6 })).toBe(true);
    expect(isHotspot({ significant: true, zScore: -3.6 })).toBe(false); // cold spot
    expect(isHotspot({ significant: false, zScore: 3.6 })).toBe(false);
  });
});

describe('cellPolygon', () => {
  it('builds a closed [lng, lat] ring for NYC', () => {
    const poly = cellPolygon(CELL);
    expect(poly.type).toBe('Polygon');
    const ring = poly.coordinates[0]!;
    expect(ring.length).toBeGreaterThanOrEqual(7); // 6 hex vertices + closing point
    expect(ring[0]).toEqual(ring[ring.length - 1]); // closed
    const [lng, lat] = ring[0]!;
    expect(lng).toBeGreaterThan(-75);
    expect(lng).toBeLessThan(-73);
    expect(lat).toBeGreaterThan(40);
    expect(lat).toBeLessThan(41);
  });
});

describe('toFeature / toFeatureCollection', () => {
  it('carries the stats and derived hotspot flag into properties', () => {
    const f = toFeature(cell());
    expect(f.properties.hotspot).toBe(true);
    expect(f.properties.zScore).toBe(3.6);
    expect(f.properties.rank).toBe(1);
  });

  it('wraps every cell into a FeatureCollection', () => {
    const fc = toFeatureCollection([cell(), cell({ cellId: '892a100d6bbffff', rank: 2 })]);
    expect(fc.type).toBe('FeatureCollection');
    expect(fc.features).toHaveLength(2);
  });
});

describe('zScoreColor', () => {
  it('maps cold z to blue and hot z to red', () => {
    expect(zScoreColor(-3)).toBe('#2166ac');
    expect(zScoreColor(0)).toBe('#f7f7d9');
    expect(zScoreColor(4)).toBe('#a50026');
  });

  it('agrees with the step expression at the boundaries', () => {
    const expr = zColorStepExpression();
    // [base, b1, c1, b2, c2, ...] — base is the first stop colour.
    expect(expr[0]).toBe(Z_COLOR_STOPS[0]!.color);
    expect(expr).toHaveLength(1 + (Z_COLOR_STOPS.length - 1) * 2);
  });
});
