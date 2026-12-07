import { describe, expect, it } from 'vitest';
import type { CellSummaryResponse } from '../src/api/types';
import { niveauDanger } from '../src/domain/niveau';
import {
  denseMonthly,
  peakHour,
  percentBelow,
  periodPhrase,
  placeName,
  riskiestDay,
  summarySentence,
  titleCase,
  topCauses,
  trend,
} from '../src/domain/resume';

describe('niveauDanger', () => {
  it('maps (z, significant) to the four levels', () => {
    expect(niveauDanger(3, true).code).toBe('tres_dangereuse');
    expect(niveauDanger(7.5, true).label).toBe('Zone très dangereuse');
    expect(niveauDanger(2.9, true).code).toBe('a_risque');
    expect(niveauDanger(5, false).code).toBe('normale');
    expect(niveauDanger(-4, false).code).toBe('normale');
    expect(niveauDanger(-2.5, true).code).toBe('plus_sure');
  });

  it('flags only the hotspot levels as dangerous', () => {
    expect(niveauDanger(4, true).dangerous).toBe(true);
    expect(niveauDanger(1, true).dangerous).toBe(true);
    expect(niveauDanger(4, false).dangerous).toBe(false);
    expect(niveauDanger(-4, true).dangerous).toBe(false);
  });
});

describe('titleCase / placeName', () => {
  it('title-cases street names', () => {
    expect(titleCase('BROOKLYN QUEENS EXPRESSWAY')).toBe('Brooklyn Queens Expressway');
    expect(titleCase('58 STREET')).toBe('58 Street');
  });

  it('joins neighbourhood and main street, with fallbacks', () => {
    const streets = [{ label: 'BROOKLYN QUEENS EXPRESSWAY', count: 9 }];
    expect(placeName({ ntaName: 'Woodside', borough: 'QUEENS', topStreets: streets })).toBe(
      'Woodside · Brooklyn Queens Expressway',
    );
    expect(placeName({ ntaName: null, borough: 'STATEN ISLAND', topStreets: [] })).toBe(
      'Staten Island',
    );
    expect(placeName({ ntaName: null, borough: null, topStreets: streets })).toBe(
      'Brooklyn Queens Expressway',
    );
    expect(placeName({ ntaName: null, borough: null, topStreets: [] })).toBe('Hors quartier');
  });
});

describe('peakHour / riskiestDay', () => {
  it('finds the busiest 2-hour slot, wrapping past midnight', () => {
    const hours = new Array<number>(24).fill(1);
    hours[17] = 9;
    hours[18] = 8;
    expect(peakHour(hours)).toBe(17);
    const night = new Array<number>(24).fill(0);
    night[23] = 5;
    night[0] = 5;
    expect(peakHour(night)).toBe(23);
    expect(peakHour(new Array<number>(24).fill(0))).toBeNull();
  });

  it('finds the weekday with the most crashes', () => {
    expect(riskiestDay([1, 2, 3, 9, 2, 1, 0])).toBe(3);
    expect(riskiestDay([0, 0, 0, 0, 0, 0, 0])).toBeNull();
  });
});

describe('trend / denseMonthly', () => {
  it('compares halves with a ±20 % band', () => {
    expect(trend([2, 2, 2, 5, 5, 5])).toBe('hausse');
    expect(trend([5, 5, 5, 2, 2, 2])).toBe('baisse');
    expect(trend([4, 4, 4, 4, 4, 4])).toBe('stable');
    expect(trend([0, 1, 0, 1])).toBe('insuffisant');
  });

  it('fills missing months with zero across a year boundary', () => {
    const months = [
      { month: '2025-11-01', nFatal: 1, nInjury: 3, nNoInjury: 0, nCyclistHurt: 0 },
      { month: '2026-02-01', nFatal: 0, nInjury: 7, nNoInjury: 0, nCyclistHurt: 0 },
    ];
    expect(denseMonthly(months, 'nInjury', '2025-11-01', '2026-02-01')).toEqual([3, 0, 0, 7]);
  });
});

describe('topCauses', () => {
  it('drops uninformative values and translates the rest', () => {
    const causes = topCauses(
      [
        { label: 'Does Not Apply', count: 11 },
        { label: 'Driver Inattention/Distraction', count: 8 },
        { label: 'Unspecified', count: 5 },
        { label: 'Following Too Closely', count: 4 },
        { label: 'Pavement Slippery', count: 3 },
        { label: 'Some New Factor', count: 2 },
      ],
      40,
    );
    expect(causes.map((c) => c.label)).toEqual([
      'Inattention du conducteur',
      'Distance de sécurité trop courte',
      'Chaussée glissante',
    ]);
    expect(causes[0]!.pct).toBe(20);
    expect(topCauses([{ label: 'Some New Factor', count: 2 }], 4)[0]!.label).toBe(
      'Some New Factor',
    );
  });
});

describe('percentBelow / periodPhrase', () => {
  it('never claims 100 %', () => {
    expect(percentBelow(1, 7621)).toBe(99);
    expect(percentBelow(4746, 7621)).toBe(37);
  });

  it('phrases the analysed period', () => {
    expect(periodPhrase('last36m', '2023-12-01', '2026-11-01')).toBe('en 3 ans');
    expect(periodPhrase('2024', '2024-01-01', '2024-12-01')).toBe('en 2024');
    expect(periodPhrase('last36m', null, null)).toBe('');
  });
});

describe('summarySentence', () => {
  it('builds the one-line summary from the data', () => {
    const hours = new Array<number>(24).fill(0);
    hours[17] = 10;
    hours[18] = 8;
    const s = {
      window: 'last36m',
      from: '2023-12-01',
      to: '2026-11-01',
      totalCrashes: 50,
      hourOfDay: hours,
      topStreets: [{ label: 'BROOKLYN QUEENS EXPRESSWAY', count: 40 }],
      topFactors: [
        { label: 'Unspecified', count: 20 },
        { label: 'Driver Inattention/Distraction', count: 12 },
      ],
    } as unknown as CellSummaryResponse;
    expect(summarySentence(s)).toBe(
      '50 accidents en 3 ans, surtout entre 17 h et 19 h, principalement sur Brooklyn Queens Expressway. Cause la plus fréquente : inattention du conducteur.',
    );
  });
});
