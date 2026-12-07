import { describe, expect, it } from 'vitest';
import type { CrashProperties } from '../src/api/types';
import {
  SEVERITIES,
  SEVERITY_META,
  WEEKDAY_LABELS,
  crashLocation,
  formatTime,
  severityColor,
  severityLabel,
  victimsLine,
} from '../src/domain/crashes';

function props(overrides: Partial<CrashProperties> = {}): CrashProperties {
  return {
    collisionId: '1',
    crashDate: '2026-10-07',
    crashTime: '18:45:00',
    severity: 'injury',
    nKilled: 0,
    nInjured: 0,
    nPedInjured: 0,
    nCycInjured: 0,
    nMotoInjured: 0,
    onStreet: null,
    crossStreet: null,
    factor1: null,
    vehicleType1: null,
    ...overrides,
  };
}

describe('severity palette', () => {
  it('maps the three classes to distinct fatal/injury/no-injury colours', () => {
    expect(SEVERITIES).toEqual(['fatal', 'injury', 'no_injury']);
    const colors = new Set(SEVERITIES.map((s) => SEVERITY_META[s].color));
    expect(colors.size).toBe(3);
    expect(severityColor('fatal')).toBe(SEVERITY_META.fatal.color);
    expect(severityLabel('no_injury')).toBe('Sans blessé');
  });

  it('falls back gracefully for an unknown severity', () => {
    expect(severityLabel('bogus')).toBe('bogus');
    expect(severityColor('bogus')).toBe('#9e9e9e');
  });
});

describe('formatTime', () => {
  it('trims seconds and handles a null time', () => {
    expect(formatTime('18:45:00')).toBe('18:45');
    expect(formatTime(null)).toBe('—');
  });
});

describe('crashLocation', () => {
  it('joins on & cross, or falls back to whichever exists', () => {
    expect(crashLocation({ onStreet: 'ATLANTIC AVE', crossStreet: 'FLATBUSH AVE' })).toBe(
      'ATLANTIC AVE & FLATBUSH AVE',
    );
    expect(crashLocation({ onStreet: 'ATLANTIC AVE', crossStreet: null })).toBe('ATLANTIC AVE');
    expect(crashLocation({ onStreet: null, crossStreet: null })).toBe('—');
  });
});

describe('victimsLine', () => {
  it('summarises victims with French plurals, or says none', () => {
    expect(victimsLine(props({ nKilled: 1, nInjured: 2, nCycInjured: 1 }))).toBe(
      '1 tué · 2 blessés · 1 cycliste',
    );
    expect(victimsLine(props())).toBe('Aucun blessé');
  });
});

describe('weekday labels', () => {
  it('has 7 labels starting Monday', () => {
    expect(WEEKDAY_LABELS).toHaveLength(7);
    expect(WEEKDAY_LABELS[0]).toBe('Lun');
    expect(WEEKDAY_LABELS[6]).toBe('Dim');
  });
});
