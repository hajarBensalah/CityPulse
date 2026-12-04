import 'maplibre-gl/dist/maplibre-gl.css';
import './style.css';

import { api } from './api/client';
import { toFeatureCollection } from './domain/gistar';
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
const sidePanel = new SidePanel(provenance);
const ranking = new RankingList((cellId) => {
  map.flyToCell(cellId);
  void sidePanel.showCell(cellId, store.get());
});

const map = new HotspotMap('map', {
  onCellClick: (cellId) => void sidePanel.showCell(cellId, store.get()),
  onClusterClick: (clusterId, nCells, timeWindow, variable) =>
    sidePanel.showCluster(clusterId, nCells, timeWindow, variable),
});

mountControls(store);
void provenance.init();

let loadToken = 0;

/** Load the hotspot + cluster layers for a selection and refresh the UI. */
async function loadLayers(sel: Selection): Promise<void> {
  const myToken = ++loadToken;
  ranking.setLoading();
  setBusy(true);
  try {
    const [gistar, clusters] = await Promise.all([
      api.getGistar({ window: sel.window, variable: sel.variable, limit: MAX_PAGE_SIZE }),
      api.getClusters({ window: sel.window, variable: sel.variable }),
    ]);
    if (myToken !== loadToken) return;

    map.setHotspots(toFeatureCollection(gistar.cells));
    map.setClusters(clusters);
    ranking.setCells(gistar.cells, gistar.totalTests);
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
}

store.subscribe((sel) => void loadLayers(sel));
void loadLayers(store.get());
