import React, { useEffect, useRef, useState } from 'react';

/**
 * ══════════════════════════════════════════════════════
 *  MapPanel — Leaflet (modo actual)
 *
 *  FUTURO — MODO 3D CON MAPLIBRE GL JS:
 *  Para activar la vista 3D con extrusión de predios:
 *  1. En index.html: descomentar los scripts de MapLibre GL JS
 *     y comentar los de Leaflet.
 *  2. En este archivo: comentar el bloque "MODO LEAFLET"
 *     y descomentar el bloque "MODO 3D MAPLIBRE" al final.
 *  El código MapLibre completo está guardado al final del archivo.
 * ══════════════════════════════════════════════════════
 */

interface MapPanelProps {
  geometry?: any;
  currentClave?: string;
  onMarkerClick?: (clave: string) => void;
}

type TileKey = 'dark' | 'light' | 'satellite';

const TILES: Record<TileKey, { label: string; url: string; maxNativeZoom: number }> = {
  dark: {
    label: '🌑 Oscuro',
    url: 'https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png',
    maxNativeZoom: 19,
  },
  light: {
    label: '☀️ Claro',
    url: 'https://{s}.basemaps.cartocdn.com/light_all/{z}/{x}/{y}.png',
    maxNativeZoom: 19,
  },
  satellite: {
    label: '🛰️ Satélite',
    // Esri no tiene alta resolución para Ecuador en zoom >18;
    // maxNativeZoom escala los tiles disponibles en lugar de mostrar "not available"
    url: 'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}',
    maxNativeZoom: 18,
  },
};

// ══════════════════════════════════════════════════════
//  MODO LEAFLET (activo)
// ══════════════════════════════════════════════════════
const PIN_SVG = (size = 32) => `
  <svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size * 1.35}" viewBox="0 0 32 43">
    <filter id="ps" x="-40%" y="-40%" width="180%" height="180%">
      <feDropShadow dx="0" dy="2" stdDeviation="2.5" flood-color="rgba(0,0,0,0.45)"/>
    </filter>
    <g filter="url(#ps)">
      <path d="M16 1C9.37 1 4 6.37 4 13c0 8.5 12 28 12 28s12-19.5 12-28C28 6.37 22.63 1 16 1z" fill="#ff8800"/>
      <circle cx="16" cy="13" r="5" fill="white" opacity="0.95"/>
    </g>
  </svg>
`.trim();

const MapPanel: React.FC<MapPanelProps> = ({ geometry, currentClave, onMarkerClick }) => {
  const mapRef          = useRef<any>(null);
  const geojsonLayerRef = useRef<any>(null);
  const tileLayerRef    = useRef<any>(null);
  const markerRef       = useRef<any>(null);
  const markersLayerRef = useRef<any[]>([]);
  const [activeTile, setActiveTile] = useState<TileKey>('dark');

  // ── Init mapa ──────────────────────────────────────────────────
  useEffect(() => {
    const L = (window as any).L;
    if (!L || mapRef.current) return;

    mapRef.current = L.map('sgmap', {
      zoomControl: false,
      attributionControl: false,
    }).setView([-0.988, -77.818], 15);

    tileLayerRef.current = L.tileLayer(TILES.dark.url, {
      maxZoom: 22,
      maxNativeZoom: TILES.dark.maxNativeZoom,
    }).addTo(mapRef.current);

    L.control.zoom({ position: 'topright' }).addTo(mapRef.current);

    return () => { mapRef.current?.remove(); mapRef.current = null; };
  }, []);

  // ── Cambiar capa de tiles ──────────────────────────────────────
  useEffect(() => {
    const L = (window as any).L;
    if (!L || !mapRef.current || !tileLayerRef.current) return;
    mapRef.current.removeLayer(tileLayerRef.current);
    tileLayerRef.current = L.tileLayer(TILES[activeTile].url, {
      maxZoom: 22,
      maxNativeZoom: TILES[activeTile].maxNativeZoom,
    }).addTo(mapRef.current);
  }, [activeTile]);

  // ── helpers ────────────────────────────────────────────────────
  const clearMarkers = (L: any) => {
    markersLayerRef.current.forEach(m => mapRef.current?.removeLayer(m));
    markersLayerRef.current = [];
    if (markerRef.current) { mapRef.current?.removeLayer(markerRef.current); markerRef.current = null; }
  };

  const makePinIcon = (L: any, size = 32) => L.divIcon({
    className: '',
    html: PIN_SVG(size),
    iconSize: [size, size * 1.35],
    iconAnchor: [size / 2, size * 1.35],
  });

  // ── Dibujar geometría del predio ───────────────────────────────
  useEffect(() => {
    const L = (window as any).L;
    if (!L || !mapRef.current || !geometry) return;

    if (geojsonLayerRef.current) mapRef.current.removeLayer(geojsonLayerRef.current);
    clearMarkers(L);

    try {
      let geoData: any;

      if (typeof geometry === 'string' && geometry.startsWith('MOCK_TEST')) {
        geoData = {
          type: 'Polygon',
          coordinates: [[[-77.8192,-0.9878],[-77.8185,-0.9878],[-77.8185,-0.9872],[-77.8192,-0.9872],[-77.8192,-0.9878]]],
        };
      } else {
        geoData = typeof geometry === 'string' ? JSON.parse(geometry) : geometry;
        if (geoData?.data?.geometriaGeoJson) {
          geoData = typeof geoData.data.geometriaGeoJson === 'string'
            ? JSON.parse(geoData.data.geometriaGeoJson) : geoData.data.geometriaGeoJson;
        }
      }

      // Transformar UTM → WGS84
      const proj4 = (window as any).proj4;
      if (proj4) {
        const utm18s = '+proj=utm +zone=18 +south +ellps=GRS80 +towgs84=0,0,0,0,0,0,0 +units=m +no_defs';
        const wgs84  = '+proj=longlat +datum=WGS84 +no_defs';
        const tr = (c: any): any => {
          if (Array.isArray(c) && typeof c[0] === 'number')
            return (Math.abs(c[0]) > 180 || Math.abs(c[1]) > 90) ? proj4(utm18s, wgs84, c) : c;
          return Array.isArray(c) ? c.map(tr) : c;
        };
        if (geoData.type === 'FeatureCollection') geoData.features = geoData.features.map((f:any) => { f.geometry.coordinates = tr(f.geometry.coordinates); return f; });
        else if (geoData.type === 'Feature')      geoData.geometry.coordinates = tr(geoData.geometry.coordinates);
        else if (geoData.coordinates)             geoData.coordinates = tr(geoData.coordinates);
      }

      // Capa principal
      geojsonLayerRef.current = L.geoJSON(geoData, {
        style: { color: '#ff8800', weight: 3, opacity: 0.95, fillColor: '#ff8800', fillOpacity: 0.25 },
      }).addTo(mapRef.current);

      // Halo / glow exterior
      L.geoJSON(geoData, {
        style: { color: '#ff8800', weight: 12, opacity: 0.15, fill: false },
      }).addTo(mapRef.current);

      const bounds = geojsonLayerRef.current.getBounds();
      if (!bounds.isValid()) return;

      const pinIcon = makePinIcon(L, 28);

      if (geoData.type === 'FeatureCollection' && geoData.features?.length) {
        // Pin en el centroide de cada feature
        geoData.features.forEach((feature: any) => {
          try {
            const fLayer = L.geoJSON(feature);
            const fBounds = fLayer.getBounds();
            if (!fBounds.isValid()) return;
            const center = fBounds.getCenter();
            const clave: string = feature.properties?.clave || '';
            const pin = L.marker(center, { icon: pinIcon })
              .addTo(mapRef.current);
            if (clave && onMarkerClick) {
              pin.on('click', () => onMarkerClick(clave));
              pin.bindTooltip(clave, { direction: 'top', offset: [0, -30], opacity: 0.92 });
            }
            markersLayerRef.current.push(pin);
          } catch (_) {}
        });
        mapRef.current.fitBounds(bounds, { padding: [60, 60], maxZoom: 16, animate: true });
      } else {
        // Predio único — pin en el centro del bbox
        const center = bounds.getCenter();
        const clave: string = geoData.properties?.clave || geoData.clave || currentClave || '';
        const pin = L.marker(center, { icon: pinIcon })
          .addTo(mapRef.current);
        if (clave && onMarkerClick) {
          pin.on('click', () => onMarkerClick(clave));
          pin.bindTooltip(clave, { direction: 'top', offset: [0, -30], opacity: 0.92 });
        }
        markerRef.current = pin;
        mapRef.current.fitBounds(bounds, { padding: [60, 60], maxZoom: 18, animate: true });
      }
    } catch (e) {
      console.error('[MapPanel] Error procesando geometría:', e);
    }
  }, [geometry]);

  return (
    <div style={{ width: '100%', height: '100%', position: 'relative' }}>
      <div id="sgmap" style={{ width: '100%', height: '100%' }} />

      {/* ── Selector de capas ── */}
      <div style={{
        position: 'absolute', top: 14, left: 14, zIndex: 500,
        display: 'flex', flexDirection: 'column', gap: 4,
      }}>
        {(Object.keys(TILES) as TileKey[]).map(key => (
          <button key={key} onClick={() => setActiveTile(key)} style={{
            padding: '6px 13px', borderRadius: 8, fontSize: 11, fontWeight: 600,
            background: activeTile === key ? 'rgba(255,136,0,0.9)' : 'rgba(13,27,46,0.82)',
            border: '1px solid ' + (activeTile === key ? '#ff8800' : 'rgba(255,255,255,0.12)'),
            color: activeTile === key ? '#fff' : '#94a3b8',
            cursor: 'pointer', fontFamily: 'inherit', backdropFilter: 'blur(8px)',
            boxShadow: activeTile === key ? '0 0 12px rgba(255,136,0,0.4)' : 'none',
            transition: 'all 0.2s', whiteSpace: 'nowrap',
          }}>
            {TILES[key].label}
          </button>
        ))}

        {/* Botón 3D — oculto hasta activar MapLibre GL JS (ver bloque FUTURO al final del archivo) */}
      </div>

      <style>{`
        .leaflet-div-icon { background: transparent !important; border: none !important; }
      `}</style>
    </div>
  );
};

export default MapPanel;

/*
 * ══════════════════════════════════════════════════════════════════
 *  FUTURO — MODO 3D CON MAPLIBRE GL JS
 *  (código completo listo para activar)
 *
 *  PASOS PARA ACTIVAR:
 *  1. En index.html descomentar MapLibre y comentar Leaflet
 *  2. Reemplazar el componente MapPanel de arriba por este bloque
 *
 * ══════════════════════════════════════════════════════════════════

import React, { useEffect, useRef, useState } from 'react';

type TileKey3D = 'dark' | 'light' | 'satellite';

const TILE_URLS_3D: Record<TileKey3D, string[]> = {
  dark: [
    'https://a.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png',
    'https://b.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png',
    'https://c.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png',
  ],
  light: [
    'https://a.basemaps.cartocdn.com/light_all/{z}/{x}/{y}.png',
    'https://b.basemaps.cartocdn.com/light_all/{z}/{x}/{y}.png',
    'https://c.basemaps.cartocdn.com/light_all/{z}/{x}/{y}.png',
  ],
  satellite: [
    'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}',
  ],
};

const buildStyle3D = (tile: TileKey3D) => ({
  version: 8 as const,
  glyphs: 'https://demotiles.maplibre.org/font/{fontstack}/{range}.pbf',
  sources: {
    base: {
      type: 'raster' as const,
      tiles: TILE_URLS_3D[tile],
      tileSize: 256,
      maxzoom: tile === 'satellite' ? 18 : 19,
    },
  },
  layers: [{ id: 'base', type: 'raster' as const, source: 'base' }],
});

const getBounds3D = (geoData: any): [[number,number],[number,number]] | null => {
  const coords: [number,number][] = [];
  const collect = (c: any) => {
    if (typeof c[0] === 'number') { coords.push(c as [number,number]); return; }
    c.forEach(collect);
  };
  try {
    if      (geoData.type === 'Polygon')      collect(geoData.coordinates);
    else if (geoData.type === 'MultiPolygon') geoData.coordinates.forEach((p:any) => collect(p));
    else if (geoData.type === 'Feature')      collect(geoData.geometry.coordinates);
    if (!coords.length) return null;
    const lngs = coords.map(c => c[0]);
    const lats  = coords.map(c => c[1]);
    return [[Math.min(...lngs), Math.min(...lats)], [Math.max(...lngs), Math.max(...lats)]];
  } catch { return null; }
};

const MapPanel: React.FC<{ geometry?: any }> = ({ geometry }) => {
  const mapRef   = useRef<any>(null);
  const geoRef   = useRef<any>(null);
  const [activeTile, setActiveTile] = useState<TileKey3D>('dark');
  const [is3D, setIs3D]             = useState(false);

  useEffect(() => {
    const ml = (window as any).maplibregl;
    if (!ml || mapRef.current) return;
    mapRef.current = new ml.Map({
      container: 'sgmap',
      style: buildStyle3D('dark'),
      center: [-77.818, -0.988],
      zoom: 15, pitch: 0, bearing: 0,
      attributionControl: false, antialias: true,
    });
    mapRef.current.addControl(new ml.NavigationControl({ showCompass: true }), 'top-right');
    return () => { mapRef.current?.remove(); mapRef.current = null; };
  }, []);

  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    const apply = () => {
      map.setStyle(buildStyle3D(activeTile));
      map.once('style.load', () => { if (geoRef.current) drawPredio3D(geoRef.current, map); });
    };
    map.isStyleLoaded() ? apply() : map.once('load', apply);
  }, [activeTile]);

  useEffect(() => {
    mapRef.current?.easeTo({ pitch: is3D ? 58 : 0, bearing: is3D ? -18 : 0, duration: 900 });
  }, [is3D]);

  useEffect(() => {
    const map = mapRef.current;
    if (!geometry || !map) return;
    try {
      let geoData: any = typeof geometry === 'string' ? JSON.parse(geometry) : geometry;
      if (geoData?.data?.geometriaGeoJson)
        geoData = typeof geoData.data.geometriaGeoJson === 'string'
          ? JSON.parse(geoData.data.geometriaGeoJson) : geoData.data.geometriaGeoJson;
      const proj4 = (window as any).proj4;
      if (proj4) {
        const utm18s = '+proj=utm +zone=18 +south +ellps=GRS80 +towgs84=0,0,0,0,0,0,0 +units=m +no_defs';
        const wgs84  = '+proj=longlat +datum=WGS84 +no_defs';
        const tr = (c: any): any => {
          if (Array.isArray(c) && typeof c[0] === 'number')
            return (Math.abs(c[0]) > 180 || Math.abs(c[1]) > 90) ? proj4(utm18s, wgs84, c) : c;
          return Array.isArray(c) ? c.map(tr) : c;
        };
        if (geoData.coordinates) geoData.coordinates = tr(geoData.coordinates);
        else if (geoData.type === 'Feature') geoData.geometry.coordinates = tr(geoData.geometry.coordinates);
      }
      geoRef.current = geoData;
      map.isStyleLoaded() ? drawPredio3D(geoData, map) : map.once('style.load', () => drawPredio3D(geoData, map));
    } catch (e) { console.error('[MapPanel 3D]', e); }
  }, [geometry]);

  return (
    <div style={{ width: '100%', height: '100%', position: 'relative' }}>
      <div id="sgmap" style={{ width: '100%', height: '100%' }} />
      <div style={{ position: 'absolute', top: 14, left: 14, zIndex: 500, display: 'flex', flexDirection: 'column', gap: 4 }}>
        {(['dark','light','satellite'] as TileKey3D[]).map(key => (
          <button key={key} onClick={() => setActiveTile(key)} style={{
            padding: '6px 13px', borderRadius: 8, fontSize: 11, fontWeight: 600,
            background: activeTile === key ? 'rgba(255,136,0,0.9)' : 'rgba(10,20,40,0.85)',
            border: '1px solid ' + (activeTile === key ? '#ff8800' : 'rgba(255,255,255,0.1)'),
            color: activeTile === key ? '#fff' : '#94a3b8',
            cursor: 'pointer', fontFamily: 'inherit', backdropFilter: 'blur(8px)',
            boxShadow: activeTile === key ? '0 0 14px rgba(255,136,0,0.5)' : 'none',
            transition: 'all 0.2s',
          }}>
            {key === 'dark' ? '🌑 Oscuro' : key === 'light' ? '☀️ Claro' : '🛰️ Satélite'}
          </button>
        ))}
        <div style={{ height: 1, background: 'rgba(255,255,255,0.08)', margin: '2px 0' }} />
        <button onClick={() => setIs3D(v => !v)} style={{
          padding: '7px 13px', borderRadius: 8, fontSize: 11, fontWeight: 700,
          background: is3D ? 'rgba(99,179,237,0.2)' : 'rgba(10,20,40,0.85)',
          border: '1px solid ' + (is3D ? 'rgba(99,179,237,0.6)' : 'rgba(255,255,255,0.1)'),
          color: is3D ? '#90cdf4' : '#94a3b8',
          cursor: 'pointer', fontFamily: 'inherit', backdropFilter: 'blur(8px)',
          boxShadow: is3D ? '0 0 14px rgba(99,179,237,0.35)' : 'none', transition: 'all 0.2s',
        }}>
          {is3D ? '🧊 3D Activo' : '⬛ Vista 3D'}
        </button>
      </div>
    </div>
  );
};

function drawPredio3D(geoData: any, map: any) {
  ['predio-extrusion','predio-fill','predio-border','predio-glow'].forEach(id => {
    if (map.getLayer(id)) map.removeLayer(id);
  });
  if (map.getSource('predio')) map.removeSource('predio');
  map.addSource('predio', { type: 'geojson', data: geoData });
  map.addLayer({ id: 'predio-fill',      type: 'fill',           source: 'predio', paint: { 'fill-color': '#ff8800', 'fill-opacity': 0.25 } });
  map.addLayer({ id: 'predio-border',    type: 'line',           source: 'predio', paint: { 'line-color': '#ff8800', 'line-width': 3 } });
  map.addLayer({ id: 'predio-glow',      type: 'line',           source: 'predio', paint: { 'line-color': '#ff8800', 'line-width': 14, 'line-opacity': 0.18, 'line-blur': 6 } });
  map.addLayer({ id: 'predio-extrusion', type: 'fill-extrusion', source: 'predio', paint: { 'fill-extrusion-color': '#ff8800', 'fill-extrusion-height': 14, 'fill-extrusion-base': 0, 'fill-extrusion-opacity': 0.88 } });
  const getBounds3D = (g: any): [[number,number],[number,number]] | null => {
    const cs: [number,number][] = [];
    const col = (c: any) => { if (typeof c[0] === 'number') cs.push(c); else c.forEach(col); };
    try { if (g.coordinates) col(g.coordinates); else if (g.geometry?.coordinates) col(g.geometry.coordinates); } catch {}
    if (!cs.length) return null;
    return [[Math.min(...cs.map(c=>c[0])),Math.min(...cs.map(c=>c[1]))],[Math.max(...cs.map(c=>c[0])),Math.max(...cs.map(c=>c[1]))]];
  };
  const bounds = getBounds3D(geoData);
  if (bounds) {
    map.fitBounds(bounds, { padding: 80, maxZoom: 18, duration: 1200 });
    new (window as any).maplibregl.Popup({ closeButton: false, offset: 20 })
      .setLngLat([(bounds[0][0]+bounds[1][0])/2,(bounds[0][1]+bounds[1][1])/2])
      .setHTML('<div style="font-family:Inter,sans-serif"><b style="color:#ff8800">📍 Predio localizado</b><br/><small style="color:#888">SmartGAD · Catastro</small></div>')
      .addTo(map);
  }
}

 * FIN MODO 3D MAPLIBRE
 * ══════════════════════════════════════════════════════════════════
 */
