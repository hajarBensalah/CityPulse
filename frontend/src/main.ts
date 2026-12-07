import 'maplibre-gl/dist/maplibre-gl.css';
import './style.css';

import { api } from './api/client';
import { cellSummary } from './api/summaryCache';
import { niveauDanger } from './domain/niveau';
import { placeName } from './domain/resume';
import { toFeatureCollection } from './domain/gistar';
import { WindowCatalog } from './domain/windows';
import { HotspotMap } from './ui/map';
import { SelectionStore, type Selection } from './ui/state';
import { mountControls } from './ui/controls';
import { RankingList } from './ui/ranking';
import { SidePanel } from './ui/sidePanel';
import { ProvenanceBar } from './ui/provenance';
import { errorMessage, toast } from './ui/feedback';
import { mustGet } from './ui/dom';

/** The backend page-size cap for /gistar (citypulse.hotspots.max-page-size). */
const MAX_PAGE_SIZE = 500;

const store = new SelectionStore();
const provenance = new ProvenanceBar();

const map = new HotspotMap('map', {
  onCellClick: (cellId) => {
    map.flyToCell(cellId);
    void sidePanel?.showCell(cellId, store.get());
  },
  describeCell: async (cellId) => {
    const { window, variable } = store.get();
    const s = await cellSummary(cellId, window, variable);
    return { name: placeName(s), crashes: s.totalCrashes };
  },
  onClusterClick: (clusterId, nCells, timeWindow, variable) =>
    sidePanel?.showCluster(clusterId, nCells, timeWindow, variable),
});

// Created once the window catalog has loaded (it needs the resolved ranges).
let sidePanel: SidePanel | undefined;

let loadToken = 0;

/** Load the hotspot + cluster layers for a selection and refresh the UI. */
async function loadLayers(sel: Selection, ranking: RankingList): Promise<void> {
  const myToken = ++loadToken;
  ranking.setLoading();
  setBusy(true);
  try {
    // The map draws the FULL family from /gistar/layer (no 500 cap); /gistar is
    // kept only for the ranking list (ranked + capped). Both share the backend's
    // run_id cache, so this is two cheap reads. The previous layer stays on the
    // map (dimmed) until all three resolve, so switching window/variable never
    // flickers to an empty map.
    const [layer, gistar, clusters] = await Promise.all([
      api.getGistarLayer({ window: sel.window, variable: sel.variable }),
      api.getGistar({ window: sel.window, variable: sel.variable, limit: MAX_PAGE_SIZE }),
      api.getClusters({ window: sel.window, variable: sel.variable }),
    ]);
    if (myToken !== loadToken) return;

    map.setHotspots(toFeatureCollection(layer.cells));
    map.setClusters(clusters);
    sidePanel?.setGistarRunId(layer.provenance?.runId);
    ranking.setCells(
      gistar.cells,
      layer.cells.filter((c) => niveauDanger(c.z, c.significant).dangerous).length,
    );

    // Debug/test seam: expose how many features the current layers hold so the
    // Playwright smoke test can confirm the map received the whole family
    // (`hotspots` > 500, which /gistar alone could never deliver).
    (globalThis as typeof globalThis & { __cityPulse?: unknown }).__cityPulse = {
      window: sel.window,
      variable: sel.variable,
      hotspots: layer.cells.length,
      rankingCells: gistar.cells.length,
      clusters: clusters.features.length,
    };
  } catch (err) {
    if (myToken !== loadToken) return;
    const message = errorMessage(err);
    ranking.setError(message);
    toast(message);
  } finally {
    if (myToken === loadToken) setBusy(false);
  }
}

function setBusy(busy: boolean): void {
  mustGet('app').classList.toggle('busy', busy);
  mustGet('map-loading').classList.toggle('hidden', !busy);
}

/** Fetch the window catalog (ranges), then mount the UI and load the layers. */
async function bootstrap(): Promise<void> {
  let catalog: WindowCatalog;
  try {
    const res = await api.getWindows();
    catalog = new WindowCatalog(res.windows);
  } catch (err) {
    // Non-fatal: labels still work, ranges show "plage indisponible".
    catalog = new WindowCatalog([]);
    toast(errorMessage(err));
  }

  sidePanel = new SidePanel(provenance, catalog, map);
  const ranking = new RankingList(
    (cellId) => {
      map.flyToCell(cellId);
      map.selectCell(cellId);
      void sidePanel?.showCell(cellId, store.get());
    },
    (cellId) => {
      const { window, variable } = store.get();
      return cellSummary(cellId, window, variable);
    },
  );

  mountControls(store, catalog);
  void provenance.init();

  // Esc closes the panel and clears the cell's crashes + selection.
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') sidePanel?.close();
  });

  // Changing window/variable reloads the family; the open cell panel would be
  // stale (its summary/points are window+variable specific), so close it.
  store.subscribe((sel) => {
    sidePanel?.close();
    void loadLayers(sel, ranking);
  });
  void loadLayers(store.get(), ranking);
}

void bootstrap();
