import { api } from './client';
import type { CellSummaryResponse, TimeWindowCode, VariableCode } from './types';

/**
 * Cell summaries memoised per (cell, window, variable). The ranking, the hover
 * tooltip and the side panel all need a cell's place name / crash count, which
 * only /cells/{id}/summary carries (see API-GAPS.md §7); this keeps one request
 * per cell. A failed request is dropped so it can be retried.
 * shortcut: unbounded in-memory map, fine for one session of browsing; add an LRU if it grows.
 */
const cache = new Map<string, Promise<CellSummaryResponse>>();

export function cellSummary(
  cellId: string,
  window: TimeWindowCode,
  variable: VariableCode,
): Promise<CellSummaryResponse> {
  const key = `${cellId}|${window}|${variable}`;
  let hit = cache.get(key);
  if (!hit) {
    hit = api.getCellSummary({ cellId, window, variable });
    hit.catch(() => cache.delete(key));
    cache.set(key, hit);
  }
  return hit;
}
