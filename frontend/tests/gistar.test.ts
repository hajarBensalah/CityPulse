import { describe, expect, it } from 'vitest';
import type { GistarLayerCell } from '../src/api/types';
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

/** A /gistar/layer cell (compact z/p field names, carries the backend hotspot flag). */
function cell(overrides: Partial<GistarLayerCell> = {}): GistarLayerCell {
  return {
    cellId: CELL,
    z: 3.6,
    p: 0.000318,
    significant: true,
    hotspot: true,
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
  it('maps compact z/p onto the feature props and carries the backend hotspot flag', () => {
    const f = toFeature(cell());
    expect(f.id).toBe(CELL); // cellId doubles as the feature id for feature-state
    expect(f.properties.cellId).toBe(CELL);
    expect(f.properties.hotspot).toBe(true);
    expect(f.properties.zScore).toBe(3.6);
    expect(f.properties.pValue).toBe(0.000318);
  });

  it('trusts the backend hotspot flag rather than recomputing it', () => {
    // A negative-z "significant cold spot" is not a hotspot; the layer says so.
    const f = toFeature(cell({ z: -3.6, significant: true, hotspot: false }));
    expect(f.properties.hotspot).toBe(false);
  });

  it('wraps every cell into a FeatureCollection', () => {
    const fc = toFeatureCollection([cell(), cell({ cellId: '892a100d6bbffff' })]);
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
