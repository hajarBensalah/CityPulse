import maplibregl, {
  type ExpressionSpecification,
  type GeoJSONSource,
  type MapGeoJSONFeature,
  type StyleSpecification,
} from 'maplibre-gl';
import { cellToLatLng } from 'h3-js';
import type { ClustersResponse, CrashProperties } from '../api/types';
import { formatDate, formatPValue, formatZScore } from '../domain/format';
import { variableLabel } from '../domain/variables';
import { zColorStepExpression, type HotspotCollection } from '../domain/gistar';
import {
  SEVERITY_META,
  crashLocation,
  formatTime,
  severityLabel,
  victimsLine,
} from '../domain/crashes';
import { buildLegend } from './legend';

const EMPTY_FC: GeoJSON.FeatureCollection = { type: 'FeatureCollection', features: [] };

const HOTSPOTS_SRC = 'hotspots';
const CLUSTERS_SRC = 'clusters';
const CRASHES_SRC = 'crashes';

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
  private pendingCrashes: GeoJSON.FeatureCollection | null = null;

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
  // Crash popup has a close button and stays open on map click (the user reads it).
  private readonly crashPopup = new maplibregl.Popup({
    closeButton: true,
    closeOnClick: true,
    className: 'crash-popup',
    maxWidth: '280px',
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
      if (this.pendingCrashes) this.setCrashPoints(this.pendingCrashes);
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

    // Crash points: a clustered point source (clustered at low zoom, individual
    // points at street level). On top of everything so a clicked cell's crashes
    // are always visible. No glyphs in the raster basemap, so cluster circles are
    // sized by count rather than labelled.
    this.map.addSource(CRASHES_SRC, {
      type: 'geojson',
      data: EMPTY_FC,
      cluster: true,
      clusterRadius: 44,
      clusterMaxZoom: 13,
    });

    this.map.addLayer({
      id: 'crash-clusters',
      type: 'circle',
      source: CRASHES_SRC,
      filter: ['has', 'point_count'],
      paint: {
        'circle-color': '#475569',
        'circle-opacity': 0.85,
        'circle-stroke-color': '#ffffff',
        'circle-stroke-width': 1.5,
        'circle-radius': [
          'step',
          ['get', 'point_count'],
          10,
          10,
          14,
          50,
          18,
          200,
          24,
        ] as unknown as ExpressionSpecification,
      },
    });

    const severityColor = [
      'match',
      ['get', 'severity'],
      'fatal',
      SEVERITY_META.fatal.color,
      'injury',
      SEVERITY_META.injury.color,
      'no_injury',
      SEVERITY_META.no_injury.color,
      '#9e9e9e',
    ] as unknown as ExpressionSpecification;

    this.map.addLayer({
      id: 'crash-points',
      type: 'circle',
      source: CRASHES_SRC,
      filter: ['!', ['has', 'point_count']],
      paint: {
        'circle-color': severityColor,
        'circle-radius': [
          'interpolate',
          ['linear'],
          ['zoom'],
          11,
          3.5,
          16,
          7,
        ] as unknown as ExpressionSpecification,
        'circle-stroke-color': '#ffffff',
        'circle-stroke-width': 1,
        'circle-opacity': 0.9,
      },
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

    // ── crash points: click opens a popup; clicking a cluster zooms in ────
    this.map.on('mouseenter', 'crash-points', () => {
      this.map.getCanvas().style.cursor = 'pointer';
    });
    this.map.on('mouseleave', 'crash-points', () => {
      this.map.getCanvas().style.cursor = '';
    });
    this.map.on('click', 'crash-points', (e) => {
      const f = e.features?.[0];
      if (!f) return;
      const p = f.properties as unknown as CrashProperties;
      this.crashPopup.setLngLat(e.lngLat).setHTML(crashPopupHtml(p)).addTo(this.map);
    });
    this.map.on('mouseenter', 'crash-clusters', () => {
      this.map.getCanvas().style.cursor = 'pointer';
    });
    this.map.on('mouseleave', 'crash-clusters', () => {
      this.map.getCanvas().style.cursor = '';
    });
    this.map.on('click', 'crash-clusters', (e) => {
      const f = e.features?.[0];
      const clusterId = f?.properties?.['cluster_id'] as number | undefined;
      if (clusterId === undefined) return;
      const src = this.map.getSource(CRASHES_SRC) as GeoJSONSource;
      void src.getClusterExpansionZoom(clusterId).then((zoom) => {
        const geom = f?.geometry;
        if (geom && geom.type === 'Point') {
          this.map.easeTo({ center: geom.coordinates as [number, number], zoom });
        }
      });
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

  /** Draw the crashes of the selected cell (GeoJSON points, clustered). */
  setCrashPoints(collection: GeoJSON.FeatureCollection): void {
    if (!this.ready) {
      this.pendingCrashes = collection;
      return;
    }
    (this.map.getSource(CRASHES_SRC) as GeoJSONSource).setData(collection);
  }

  /** Remove all crash points (and close any open crash popup). */
  clearCrashPoints(): void {
    this.pendingCrashes = null;
    this.crashPopup.remove();
    if (!this.ready) return;
    (this.map.getSource(CRASHES_SRC) as GeoJSONSource).setData(EMPTY_FC);
  }

  /** Clear the cell selection highlight (feature-state), keeping the layer. */
  clearSelection(): void {
    if (this.selectedId !== null && this.ready) {
      this.map.setFeatureState({ source: HOTSPOTS_SRC, id: this.selectedId }, { selected: false });
    }
    this.selectedId = null;
  }

  /** Centre + zoom on an H3 cell (centroid from the id, no geo call). */
  flyToCell(cellId: string): void {
    const [lat, lng] = cellToLatLng(cellId);
    this.map.flyTo({ center: [lng, lat], zoom: 14, speed: 1.2 });
  }
}

function crashPopupHtml(p: CrashProperties): string {
  const sev = severityLabel(p.severity);
  const color = SEVERITY_META[p.severity]?.color ?? '#9e9e9e';
  const when = `${formatDate(p.crashDate)} · ${formatTime(p.crashTime)}`;
  const rows: string[] = [
    `<div class="cp-row"><span>Date</span><b>${esc(when)}</b></div>`,
    `<div class="cp-row"><span>Lieu</span><b>${esc(crashLocation(p))}</b></div>`,
    `<div class="cp-row"><span>Victimes</span><b>${esc(victimsLine(p))}</b></div>`,
  ];
  if (p.factor1)
    rows.push(`<div class="cp-row"><span>Facteur</span><b>${esc(p.factor1)}</b></div>`);
  if (p.vehicleType1)
    rows.push(`<div class="cp-row"><span>Véhicule</span><b>${esc(p.vehicleType1)}</b></div>`);
  return `
    <div class="cp">
      <div class="cp-sev" style="--sev:${color}">${esc(sev)}</div>
      ${rows.join('')}
    </div>`;
}

/** Escape user-facing text before putting it in popup HTML. */
function esc(s: string): string {
  return s.replace(/[&<>"']/g, (c) =>
    c === '&' ? '&amp;' : c === '<' ? '&lt;' : c === '>' ? '&gt;' : c === '"' ? '&quot;' : '&#39;',
  );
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
