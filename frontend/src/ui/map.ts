import maplibregl, {
  type ExpressionSpecification,
  type GeoJSONSource,
  type StyleSpecification,
} from 'maplibre-gl';
import { cellToLatLng } from 'h3-js';
import type { ClustersResponse } from '../api/types';
import { zColorStepExpression, type HotspotCollection } from '../domain/gistar';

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
  }

  private addLayers(): void {
    this.map.addSource(HOTSPOTS_SRC, { type: 'geojson', data: EMPTY_FC });
    this.map.addSource(CLUSTERS_SRC, { type: 'geojson', data: EMPTY_FC });

    // All scored cells: fill coloured by z-score (data-driven step expression).
    const fillColor = [
      'step',
      ['get', 'zScore'],
      ...zColorStepExpression(),
    ] as unknown as ExpressionSpecification;
    this.map.addLayer({
      id: 'hotspots-fill',
      type: 'fill',
      source: HOTSPOTS_SRC,
      paint: { 'fill-color': fillColor, 'fill-opacity': 0.6 },
    });
    // Significant hotspot cells: emphasised outline.
    this.map.addLayer({
      id: 'hotspots-outline',
      type: 'line',
      source: HOTSPOTS_SRC,
      filter: ['==', ['get', 'hotspot'], true],
      paint: { 'line-color': '#111827', 'line-width': 1.5 },
    });
    // Clusters: thick outline only, so the cell colours stay visible.
    this.map.addLayer({
      id: 'clusters-line',
      type: 'line',
      source: CLUSTERS_SRC,
      paint: { 'line-color': '#6d28d9', 'line-width': 3, 'line-dasharray': [2, 1] },
    });
  }

  private wireInteractions(cb: MapCallbacks): void {
    this.map.on('click', 'hotspots-fill', (e) => {
      const props = (e.features?.[0]?.properties ?? {}) as Record<string, unknown>;
      const cellId = props['cellId'];
      if (typeof cellId === 'string') cb.onCellClick(cellId);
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
    for (const layer of ['hotspots-fill', 'clusters-line']) {
      this.map.on('mouseenter', layer, () => (this.map.getCanvas().style.cursor = 'pointer'));
      this.map.on('mouseleave', layer, () => (this.map.getCanvas().style.cursor = ''));
    }
  }

  setHotspots(collection: HotspotCollection): void {
    if (!this.ready) {
      this.pendingHotspots = collection;
      return;
    }
    (this.map.getSource(HOTSPOTS_SRC) as GeoJSONSource).setData(collection);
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
