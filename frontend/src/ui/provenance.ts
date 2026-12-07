import { api } from '../api/client';
import type { FreshnessResponse, PipelineRunSummary, Provenance } from '../api/types';
import { dataAge, formatDate, formatInstant } from '../domain/format';
import { fr } from '../i18n/fr';
import { el, clear, mustGet } from './dom';
import { errorMessage, toast } from './feedback';

const t = fr.about;

/**
 * The always-visible provenance bar: data_as_of and a data-age badge, with
 * nature, method_version, run_id and publication time in an "À propos" popover.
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

  /** methodVersion of a pipeline run, or '—' when unknown. */
  async methodVersion(runId: string | undefined): Promise<string> {
    if (!runId) return '—';
    try {
      return (await this.runsById()).get(runId)?.methodVersion ?? '—';
    } catch {
      return '—';
    }
  }

  /** Render the base freshness row (no cell selected yet). */
  private async renderBase(): Promise<void> {
    const fresh = await this.freshness();
    const collisions = fresh.sources.find((s) => s.source.includes('collisions'));
    const grid = fresh.grid[0];
    this.render(collisions?.dataAsOf ?? null, [
      kv(t.source, collisions ? collisions.source : '—'),
      kv(t.grid, grid ? grid.gridVersion : '—'),
    ]);
  }

  /**
   * Render provenance for a specific data response (a selected cell / layer),
   * enriched with method_version from the matching pipeline run.
   */
  async renderFor(nature: string, prov: Provenance | null): Promise<void> {
    if (!prov) {
      this.render(null, [
        kv(t.nature, nature),
        el('span', { class: 'prov-muted', text: t.noProvenance }),
      ]);
      return;
    }
    const methodVersion = await this.methodVersion(prov.runId);
    this.render(prov.dataAsOf, [
      natureBadge(nature),
      kv(t.method, methodVersion),
      kv(t.run, shortId(prov.runId)),
      kv(t.published, formatInstant(prov.publishedAt)),
    ]);
  }

  /** Visible: data date + age. Technical lineage: inside the "À propos" popover. */
  private render(dataAsOf: string | null, about: HTMLElement[]): void {
    const root = mustGet('provenance');
    clear(root);
    root.append(
      kv(t.dataAsOf, formatDate(dataAsOf)),
      ageBadge(dataAsOf),
      el('details', { class: 'about' }, [
        el('summary', { text: t.button }),
        el('div', { class: 'about-pop', role: 'group', 'aria-label': t.title }, about),
      ]),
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
  const cls = nature === t.observed ? 'observed' : 'calculated';
  return el('span', { class: `nature-badge ${cls}`, title: t.nature }, [nature]);
}

function shortId(id: string): string {
  return id.length > 8 ? `${id.slice(0, 8)}…` : id;
}

function ageBadge(dataAsOf: string | null): HTMLElement {
  const age = dataAge(dataAsOf);
  if (!age) return el('span', { class: 'age-badge unknown', title: t.ageTitle }, [t.ageUnknown]);
  return el('span', { class: `age-badge ${age.level}`, title: t.ageTitle }, [age.label]);
}
