import { api } from '../api/client';
import type { FreshnessResponse, PipelineRunSummary, Provenance } from '../api/types';
import { dataAge, formatDate, formatInstant } from '../domain/format';
import { el, clear, mustGet } from './dom';
import { errorMessage, toast } from './feedback';

/**
 * The always-visible provenance bar: nature, method_version, run_id, data_as_of
 * and a data-age badge.
 *
 * `method_version` is NOT in the per-endpoint provenance block; it lives on
 * ops.pipeline_run, exposed by /platform/runs. We fetch the runs once and map
 * run_id → methodVersion (see frontend/API-GAPS.md).
 */
export class ProvenanceBar {
  private runsByIdPromise: Promise<Map<string, PipelineRunSummary>> | null = null;
  private freshnessPromise: Promise<FreshnessResponse> | null = null;

  /** Load /platform/freshness + /platform/runs once; cache the promises. */
  async init(): Promise<void> {
    try {
      await this.freshness();
      await this.runsById();
      await this.renderBase();
    } catch (err) {
      toast(errorMessage(err));
    }
  }

  private runsById(): Promise<Map<string, PipelineRunSummary>> {
    this.runsByIdPromise ??= api.getRuns({ limit: 50 }).then((runs) => {
      const map = new Map<string, PipelineRunSummary>();
      for (const r of runs) map.set(r.runId, r);
      return map;
    });
    return this.runsByIdPromise;
  }

  private freshness(): Promise<FreshnessResponse> {
    this.freshnessPromise ??= api.getFreshness();
    return this.freshnessPromise;
  }

  /** Re-render the base freshness row (e.g. when the panel closes). */
  async reset(): Promise<void> {
    try {
      await this.renderBase();
    } catch (err) {
      toast(errorMessage(err));
    }
  }

  /** Render the base freshness row (no cell selected yet). */
  private async renderBase(): Promise<void> {
    const fresh = await this.freshness();
    const collisions = fresh.sources.find((s) => s.source.includes('collisions'));
    const grid = fresh.grid[0];
    const asOf = collisions?.dataAsOf ?? null;
    const root = mustGet('provenance');
    clear(root);
    root.append(
      kv('Source', collisions ? collisions.source : '—'),
      kv('Données au', formatDate(asOf)),
      ageBadge(asOf),
      kv('Grille', grid ? grid.gridVersion : '—'),
    );
  }

  /**
   * Render provenance for a specific data response (a selected cell / layer),
   * enriched with method_version from the matching pipeline run.
   */
  async renderFor(nature: string, prov: Provenance | null): Promise<void> {
    const root = mustGet('provenance');
    clear(root);
    if (!prov) {
      root.append(
        kv('Nature', nature),
        el('span', { class: 'prov-muted', text: 'aucune provenance' }),
      );
      return;
    }
    let methodVersion = '—';
    try {
      methodVersion = (await this.runsById()).get(prov.runId)?.methodVersion ?? '—';
    } catch {
      /* keep placeholder */
    }
    root.append(
      natureBadge(nature),
      kv('Méthode', methodVersion),
      kv('Run', shortId(prov.runId)),
      kv('Publié', formatInstant(prov.publishedAt)),
      kv('Données au', formatDate(prov.dataAsOf)),
      ageBadge(prov.dataAsOf),
    );
  }
}

function kv(key: string, value: string): HTMLElement {
  return el('span', { class: 'prov-item', title: value }, [
    el('span', { class: 'prov-key', text: key }),
    el('span', { class: 'prov-val', text: value }),
  ]);
}

function natureBadge(nature: string): HTMLElement {
  const cls = nature === 'OBSERVÉ' ? 'observed' : 'calculated';
  return el('span', { class: `nature-badge ${cls}`, title: 'Nature de la donnée' }, [nature]);
}

function shortId(id: string): string {
  return id.length > 8 ? `${id.slice(0, 8)}…` : id;
}

function ageBadge(dataAsOf: string | null): HTMLElement {
  const age = dataAge(dataAsOf);
  if (!age)
    return el('span', { class: 'age-badge unknown', title: 'Âge des données' }, ['âge inconnu']);
  return el('span', { class: `age-badge ${age.level}`, title: 'Âge des données' }, [age.label]);
}
