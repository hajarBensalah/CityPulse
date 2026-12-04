import { describe, expect, it } from 'vitest';
import { dataAge, formatDate, formatPValue, formatZScore, natureLabel } from '../src/domain/format';

describe('natureLabel', () => {
  it('maps backend nature codes to French', () => {
    expect(natureLabel('OBSERVED')).toBe('OBSERVÉ');
    expect(natureLabel('CALCULATED')).toBe('CALCULÉ');
  });
});

describe('formatZScore', () => {
  it('prefixes a sign and uses a decimal comma', () => {
    expect(formatZScore(3.6)).toBe('+3,60');
    expect(formatZScore(-0.8)).toBe('−0,80');
    expect(formatZScore(0)).toBe('0,00');
  });
});

describe('formatPValue', () => {
  it('uses scientific notation below 0.001', () => {
    expect(formatPValue(0.000318)).toBe('3,2e-4');
    expect(formatPValue(0)).toBe('0');
  });
  it('uses three decimals otherwise', () => {
    expect(formatPValue(0.42)).toBe('0,420');
  });
});

describe('formatDate', () => {
  it('returns an em dash for null', () => {
    expect(formatDate(null)).toBe('—');
  });
});

describe('dataAge', () => {
  const now = new Date('2026-12-04T12:00:00Z');

  it('returns null when dataAsOf is unknown', () => {
    expect(dataAge(null, now)).toBeNull();
  });

  it('labels fresh data ok (< 14 days)', () => {
    const age = dataAge('2026-11-30', now);
    expect(age?.level).toBe('ok');
    expect(age?.days).toBe(4);
  });

  it('warns between 14 and 30 days', () => {
    expect(dataAge('2026-11-15', now)?.level).toBe('warn');
  });

  it('flags stale past 30 days', () => {
    expect(dataAge('2026-09-01', now)?.level).toBe('stale');
  });

  it('never goes negative for a future date', () => {
    expect(dataAge('2027-01-01', now)?.days).toBe(0);
  });
});
