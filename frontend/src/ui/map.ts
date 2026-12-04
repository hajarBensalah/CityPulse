import maplibregl, {
  type ExpressionSpecification,
  type GeoJSONSource,
  type MapGeoJSONFeature,
  type StyleSpecification,
} from 'maplibre-gl';
import { cellToLatLng } from 'h3-js';
import type { ClustersResponse } from '../api/types';
import { formatPValue, formatZScore } from '../domain/format';
import { variableLabel } from '../domain/variables';
import { zColorStepExpression, type HotspotCollection } from '../domain/gistar';
import { buildLegend } from './legend';

const EMPTY_FC: GeoJSON.FeatureCollection = { type: 'FeatureCollection', features: [] };

const HOTSPOTS_SRC = 'hotspots';
const CLUSTERS_SRC = 'clusters';

// Open basemap, no API key: OpenStreetMap raster tiles.
const BASEMAP: StyleSpecification = {
  version: 8,
  sources: {
    osm: {
      type: 'raster',
      tiles: ['https://tile.openstreetmap.org/{z}/{x}/{y}.png'],
      tileSize: 256,
      attribution: '© OpenStreetMap',
    },
  },
  layers: [{ id: 'osm', type: 'raster', source: 'osm' }],
};

const NYC_CENTER: [number, number] = [-73.95, 40.7];

export interface MapCallbacks {
  onCellClick(cellId: string): void;
  onClusterClick(clusterId: string, nCells: number, timeWindow: string, variable: string): void;
}

/** Thin wrapper around a MapLibre map holding the hotspot + cluster layers. */
export class HotspotMap {
  private readonly map: maplibregl.Map;
  private ready = false;
  private pendingHotspots: HotspotCollection | null = null;
  private pendingClusters: ClustersResponse | null = null;

  // Feature-state ids kept in sync by hand (MapLibre has no "current" accessor).
  private hoveredId: string | null = null;
  private selectedId: string | null = null;

  private readonly cellPopup = new maplibregl.Popup({
    closeButton: false,
    closeOnClick: false,
    className: 'cell-popup',
  });
  private readonly clusterPopup = new maplibregl.Popup({
    closeButton: false,
    closeOnClick: false,
    className: 'cluster-popup',
  });

  constructor(container: string, callbacks: MapCallbacks) {
    this.map = new maplibregl.Map({
      container,
      style: BASEMAP,
      center: NYC_CENTER,
      zoom: 10,
      attributionControl: { compact: true },
    });
    this.map.addControl(new maplibregl.NavigationControl({}), 'top-right');
    this.map.on('load', () => {
      this.addLayers();
      this.ready = true;
      if (this.pendingHotspots) this.setHotspots(this.pendingHotspots);
      if (this.pendingClusters) this.setClusters(this.pendingClusters);
    });
    this.wireInteractions(callbacks);
    buildLegend(container);
  }

  private addLayers(): void {
    // promoteId lets feature-state be keyed by the stable cellId, so hover /
    // selection survive a data swap and we never diff 7,600 features by hand.
    this.map.addSource(HOTSPOTS_SRC, { type: 'geojson', data: EMPTY_FC, promoteId: 'cellId' });
    this.map.addSource(CLUSTERS_SRC, { type: 'geojson', data: EMPTY_FC });

    // Diverging z-score fill (cool z<0 → warm z>0, centred on ~0).
    const fillColor = [
      'step',
      ['get', 'zScore'],
      ...zColorStepExpression(),
    ] as unknown as ExpressionSpecification;

    // Non-hotspot cells are faded so the significant hotspots read first; the
    // hovered / selected cell is brought fully forward.
    const fillOpacity = [
      'case',
      ['boolean', ['feature-state', 'selected'], false],
      0.92,
      ['boolean', ['feature-state', 'hover'], false],
      0.85,
      ['get', 'hotspot'],
      0.8,
      0.3,
    ] as unknown as ExpressionSpecification;

    this.map.addLayer({
      id: 'hotspots-fill',
      type: 'fill',
      source: HOTSPOTS_SRC,
      paint: { 'fill-color': fillColor, 'fill-opacity': fillOpacity },
    });

    // Significant hotspot cells: bold dark outline.
    this.map.addLayer({
      id: 'hotspots-outline',
      type: 'line',
      source: HOTSPOTS_SRC,
      filter: ['==', ['get', 'hotspot'], true],
      paint: { 'line-color': '#1f2937', 'line-width': 1.4 },
    });

    // Hover / selection highlight, above the hotspot outline so it always shows.
    this.map.addLayer({
      id: 'hotspots-highlight',
      type: 'line',
      source: HOTSPOTS_SRC,
      paint: {
        'line-color': [
          'case',
          ['boolean', ['feature-state', 'selected'], false],
          '#0284c7',
          '#38bdf8',
        ] as unknown as ExpressionSpecification,
        'line-width': [
          'case',
          ['boolean', ['feature-state', 'selected'], false],
          3.5,
          ['boolean', ['feature-state', 'hover'], false],
          2,
          0,
        ] as unknown as ExpressionSpecification,
      },
    });

    // Clusters: thick dashed outline on top, so the cell colours stay visible.
    this.map.addLayer({
      id: 'clusters-line',
      type: 'line',
      source: CLUSTERS_SRC,
      paint: { 'line-color': '#6d28d9', 'line-width': 3, 'line-dasharray': [2, 1] },
    });
  }

  private wireInteractions(cb: MapCallbacks): void {
    // ── cells: hover highlight + tooltip, click selects ──────────────────
    this.map.on('mousemove', 'hotspots-fill', (e) => {
      const f = e.features?.[0];
      if (!f) return;
      this.map.getCanvas().style.cursor = 'pointer';
      const cellId = String(f.properties?.['cellId'] ?? '');
      if (cellId && cellId !== this.hoveredId) this.setHovered(cellId);
      this.cellPopup.setLngLat(e.lngLat).setHTML(cellTooltip(f)).addTo(this.map);
    });
    this.map.on('mouseleave', 'hotspots-fill', () => {
      this.map.getCanvas().style.cursor = '';
      this.setHovered(null);
      this.cellPopup.remove();
    });
    this.map.on('click', 'hotspots-fill', (e) => {
      const props = (e.features?.[0]?.properties ?? {}) as Record<string, unknown>;
      const cellId = props['cellId'];
      if (typeof cellId === 'string') {
        this.selectCell(cellId);
        cb.onCellClick(cellId);
      }
    });

    // ── clusters: hover tooltip (cells, variable), click opens the panel ──
    this.map.on('mousemove', 'clusters-line', (e) => {
      const f = e.features?.[0];
      if (!f) return;
      this.map.getCanvas().style.cursor = 'pointer';
      this.clusterPopup.setLngLat(e.lngLat).setHTML(clusterTooltip(f)).addTo(this.map);
    });
    this.map.on('mouseleave', 'clusters-line', () => {
      this.map.getCanvas().style.cursor = '';
      this.clusterPopup.remove();
    });
    this.map.on('click', 'clusters-line', (e) => {
      const p = (e.features?.[0]?.properties ?? {}) as Record<string, unknown>;
      const clusterId = p['clusterId'];
      if (typeof clusterId === 'string') {
        const nCells = typeof p['nCells'] === 'number' ? p['nCells'] : 0;
        const timeWindow = typeof p['timeWindow'] === 'string' ? p['timeWindow'] : '';
        const variable = typeof p['variable'] === 'string' ? p['variable'] : '';
        cb.onClusterClick(clusterId, nCells, timeWindow, variable);
      }
    });
  }

  private setHovered(cellId: string | null): void {
    if (this.hoveredId === cellId) return;
    if (this.hoveredId !== null) {
      this.map.setFeatureState({ source: HOTSPOTS_SRC, id: this.hoveredId }, { hover: false });
    }
    this.hoveredId = cellId;
    if (cellId !== null) {
      this.map.setFeatureState({ source: HOTSPOTS_SRC, id: cellId }, { hover: true });
    }
  }

  /** Mark a cell as the selected one; the previous selection is cleared. */
  selectCell(cellId: string): void {
    if (!this.ready) return;
    if (this.selectedId !== null) {
      this.map.setFeatureState({ source: HOTSPOTS_SRC, id: this.selectedId }, { selected: false });
    }
    this.selectedId = cellId;
    this.map.setFeatureState({ source: HOTSPOTS_SRC, id: cellId }, { selected: true });
  }

  setHotspots(collection: HotspotCollection): void {
    if (!this.ready) {
      this.pendingHotspots = collection;
      return;
    }
    (this.map.getSource(HOTSPOTS_SRC) as GeoJSONSource).setData(collection);
    // setData drops all feature-state; re-apply the selection if it survived the
    // window/variable switch, and forget a hover (the pointer may be elsewhere).
    this.hoveredId = null;
    if (this.selectedId !== null) {
      const stillHere = collection.features.some((f) => f.properties.cellId === this.selectedId);
      if (stillHere) {
        this.map.setFeatureState({ source: HOTSPOTS_SRC, id: this.selectedId }, { selected: true });
      } else {
        this.selectedId = null;
      }
    }
  }

  setClusters(clusters: ClustersResponse): void {
    if (!this.ready) {
      this.pendingClusters = clusters;
      return;
    }
    (this.map.getSource(CLUSTERS_SRC) as GeoJSONSource).setData(
      clusters as unknown as GeoJSON.FeatureCollection,
    );
  }

  /** Centre + zoom on an H3 cell (centroid from the id, no geo call). */
  flyToCell(cellId: string): void {
    const [lat, lng] = cellToLatLng(cellId);
    this.map.flyTo({ center: [lng, lat], zoom: 14, speed: 1.2 });
  }
}

function cellTooltip(f: MapGeoJSONFeature): string {
  const p = f.properties ?? {};
  const z = typeof p['zScore'] === 'number' ? formatZScore(p['zScore']) : '—';
  const pv = typeof p['pValue'] === 'number' ? formatPValue(p['pValue']) : '—';
  const hot = p['hotspot'] === true || p['hotspot'] === 'true';
  return `
    <div class="tt">
      <div class="tt-row"><span>z</span><b>${z}</b></div>
      <div class="tt-row"><span>p</span><b>${pv}</b></div>
      <div class="tt-row"><span>Point chaud</span><b>${hot ? 'oui' : 'non'}</b></div>
    </div>`;
}

function clusterTooltip(f: MapGeoJSONFeature): string {
  const p = f.properties ?? {};
  const n = typeof p['nCells'] === 'number' ? p['nCells'] : '—';
  const v = typeof p['variable'] === 'string' ? variableLabel(p['variable'] as never) : '—';
  return `
    <div class="tt">
      <div class="tt-row"><span>Cellules</span><b>${n}</b></div>
      <div class="tt-row"><span>Variable</span><b>${v}</b></div>
    </div>`;
}
