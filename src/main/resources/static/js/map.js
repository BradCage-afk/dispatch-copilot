// Leaflet map: priority pins, uncertainty circles, units gliding along their road routes (dead reckoning on a
// client-side sim clock), glowing animated routes, surge hulls, heatmap, and a pick-a-point mode.
import { api } from './api.js';
import { PRIO, UNIT_GLYPH, cssVar, reducedMotion } from './util.js';

const CENTER = [12.9716, 77.5946];
const SHAPES = {
  CRITICAL: '<path d="M11 1 L21 11 L11 21 L1 11 Z"/>',
  HIGH: '<path d="M11 2 L21 20 L1 20 Z"/>',
  MEDIUM: '<circle cx="11" cy="11" r="9"/>',
  LOW: '<rect x="3" y="3" width="16" height="16" rx="2"/>',
};
const PRIO_VAR = { CRITICAL: '--prio-critical', HIGH: '--prio-high', MEDIUM: '--prio-medium', LOW: '--prio-low' };
const STATUS_VAR = { AVAILABLE: '--unit-available', EN_ROUTE: '--unit-enroute', ON_SCENE: '--unit-onscene', RETURNING: '--unit-returning', UNAVAILABLE: '--unit-unavailable' };

let basemapCache;

/** Simulation clock estimated in the browser between server updates. */
export const simClock = {
  base: Date.now(), perf: performance.now(), speed: 20, paused: false,
  now() { return this.base + (this.paused ? 0 : (performance.now() - this.perf) * this.speed); },
  sync(simNow, speed, paused) {
    // Re-anchor without visible jumps: blend small drifts, snap large ones.
    const est = this.now(), drift = simNow - est;
    this.base = Math.abs(drift) > 30_000 ? simNow : est + drift * 0.5;
    this.perf = performance.now();
    if (speed != null) this.speed = speed;
    if (paused != null) this.paused = paused;
  },
};

/** Precomputed polyline for fast position-at-fraction lookups. */
function track(points, start, end) {
  const pts = points.map(p => L.latLng(p[0], p[1]));
  const cum = [0];
  for (let k = 1; k < pts.length; k++) cum.push(cum[k - 1] + pts[k - 1].distanceTo(pts[k]));
  return { pts, cum, total: cum[cum.length - 1] || 1, start, end };
}
function along(t, f) {
  const d = Math.max(0, Math.min(1, f)) * t.total;
  let k = 1;
  while (k < t.cum.length - 1 && t.cum[k] < d) k++;
  const a = t.pts[k - 1], b = t.pts[k] || a, seg = (t.cum[k] - t.cum[k - 1]) || 1, u = (d - t.cum[k - 1]) / seg;
  return [a.lat + (b.lat - a.lat) * u, a.lng + (b.lng - a.lng) * u];
}

export class LiveMap {
  constructor(container, { zoom = 12, interactive = true, onSelect, onDrag, onUnit, onContext } = {}) {
    this.map = L.map(container, { zoomControl: interactive, attributionControl: interactive, zoomSnap: 0.25, wheelPxPerZoomLevel: 90 })
      .setView(CENTER, zoom);
    this.onSelect = onSelect; this.onDrag = onDrag; this.onUnit = onUnit;
    this.pins = new Map(); this.circles = new Map(); this.units = new Map(); this.routes = new Map(); this.tracks = new Map();
    this.selected = null;
    this.tileErrors = 0;
    const tiles = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 18, attribution: '© OpenStreetMap contributors' }).addTo(this.map);
    tiles.on('tileerror', () => { if (++this.tileErrors === 4) this.offlineBasemap(); });
    if (!navigator.onLine) this.offlineBasemap();
    if (onContext) this.map.on('contextmenu', (e) => { e.originalEvent.preventDefault(); onContext(e.latlng); });
    this.map.on('click', (e) => { if (this.picking) { const cb = this.picking; this.stopPick(); cb(e.latlng); } });
    this.loop();
  }

  async offlineBasemap() {
    if (this.basemap) return;
    basemapCache ||= api('/api/basemap');
    const lines = await basemapCache;
    this.basemap = L.polyline(lines, { color: cssVar('--basemap-road'), weight: 1.2, interactive: false }).addTo(this.map);
    this.basemap.bringToBack();
  }

  /** One animation loop for every moving unit: position = route at (simNow - legStart) / (arriveAt - legStart). */
  loop() {
    const frame = () => {
      const now = simClock.now();
      for (const [id, t] of this.tracks) {
        const m = this.units.get(id);
        if (!m) continue;
        const f = (now - t.start) / Math.max(1, t.end - t.start);
        m.setLatLng(along(t, f));
      }
      this.raf = requestAnimationFrame(frame);
    };
    this.raf = requestAnimationFrame(frame);
  }

  // ---------------------------------------------------------------- incidents
  setIncident(i) {
    const color = cssVar(PRIO_VAR[i.priorityLabel]);
    const sel = this.selected === i.id;
    const html = `<div class="pin ${sel ? 'selected' : ''}" title="${PRIO[i.priorityLabel].label}">
      ${i.priorityLabel === 'CRITICAL' ? '<span class="ring"></span>' : ''}
      <svg viewBox="0 0 22 22" style="color:${color}" fill="currentColor">${SHAPES[i.priorityLabel]}</svg></div>`;
    const icon = L.divIcon({ html, className: '', iconSize: [22, 22], iconAnchor: [11, 11] });
    let pin = this.pins.get(i.id);
    const ll = [i.lat, i.lon];
    if (!pin) {
      pin = L.marker(ll, { icon, draggable: !!this.onDrag, keyboard: true, title: `#${i.id} ${i.type}`, zIndexOffset: 500 }).addTo(this.map);
      pin.on('click', () => this.onSelect && this.onSelect(i.id));
      pin.on('dragend', () => { const p = pin.getLatLng(); this.onDrag && this.onDrag(i.id, p.lat, p.lng); });
      this.pins.set(i.id, pin);
    } else {
      if (pin._prio !== i.priorityLabel || pin._sel !== sel) pin.setIcon(icon);
      if (!pin.getLatLng().equals(ll)) pin.setLatLng(ll);
    }
    pin._prio = i.priorityLabel; pin._sel = sel;
    pin.bindTooltip(`#${i.id} ${i.type} · ${i.locationName}<br>${PRIO[i.priorityLabel].icon} ${i.priorityLabel} ${Math.round(i.priorityScore)}`, { direction: 'top', offset: [0, -10] });

    let c = this.circles.get(i.id);
    const opts = { radius: i.uncertaintyM, color, weight: 1, opacity: 0.6, dashArray: '4 4', fillOpacity: 0.07, interactive: false };
    if (!c) { c = L.circle(ll, opts).addTo(this.map); this.circles.set(i.id, c); }
    else { c.setLatLng(ll); c.setRadius(i.uncertaintyM); c.setStyle(opts); }
  }

  removeIncident(id) {
    this.pins.get(id)?.remove(); this.pins.delete(id);
    this.circles.get(id)?.remove(); this.circles.delete(id);
  }

  select(id, pan = true) {
    const prev = this.selected;
    this.selected = id;
    for (const pid of [prev, id]) { const pin = this.pins.get(pid); if (pin) pin._sel = undefined; }
    const pin = this.pins.get(id);
    if (pin && pan) {
      if (reducedMotion()) this.map.panTo(pin.getLatLng(), { animate: false });
      else this.map.flyTo(pin.getLatLng(), Math.max(this.map.getZoom(), 13), { duration: 0.8, easeLinearity: 0.2 });
    }
  }

  // ---------------------------------------------------------------- units
  setUnit(u) {
    const color = cssVar(STATUS_VAR[u.status] || '--unit-available');
    let m = this.units.get(u.id);
    const html = `<div class="unit-marker ${u.mutualAid ? 'mutual' : ''}" style="--c:${color};background:${color}" title="${u.id}">${UNIT_GLYPH[u.type] || '?'}</div>`;
    if (!m) {
      m = L.marker([u.lat, u.lon], { icon: L.divIcon({ html, className: '', iconSize: [24, 24], iconAnchor: [2, 2] }), zIndexOffset: 1000, keyboard: false });
      m.on('click', () => this.onUnit && this.onUnit(u.id));
      m.addTo(this.map);
      this.units.set(u.id, m);
    } else if (m._status !== u.status || m._mutual !== u.mutualAid) {
      m.setIcon(L.divIcon({ html, className: '', iconSize: [24, 24], iconAnchor: [2, 2] }));
    }
    m._status = u.status; m._mutual = u.mutualAid;
    m.bindTooltip(`${u.id} · ${u.status.replace('_', ' ').toLowerCase()}${u.incidentId ? ' → #' + u.incidentId : ''}`, { direction: 'top', offset: [10, -4] });
    if (u.route && u.legStart != null && u.arriveAt != null && !reducedMotion()) {
      this.tracks.set(u.id, track(u.route, u.legStart, u.arriveAt));
    } else {
      this.tracks.delete(u.id);
      this.moveUnit(u.id, u.lat, u.lon);
    }
    if (u.route) this.setRoute(u.id, u.route, u.status === 'RETURNING', u.status === 'AVAILABLE');
    else if (u.status === 'ON_SCENE' || u.status === 'AVAILABLE') this.clearRoute(u.id);
  }

  removeUnit(id) { this.units.get(id)?.remove(); this.units.delete(id); this.tracks.delete(id); this.clearRoute(id); }

  /** Server position report: units on a known route are animated locally; others glide to the new point. */
  moveUnit(id, lat, lon, ms = 900) {
    const m = this.units.get(id);
    if (!m || this.tracks.has(id)) return;
    const from = m.getLatLng();
    if (reducedMotion() || from.distanceTo([lat, lon]) > 5000) { m.setLatLng([lat, lon]); return; }
    const t0 = performance.now();
    cancelAnimationFrame(m._raf);
    const ease = (x) => 1 - Math.pow(1 - x, 3);
    const step = (t) => {
      const f = ease(Math.min(1, (t - t0) / ms));
      m.setLatLng([from.lat + (lat - from.lat) * f, from.lng + (lon - from.lng) * f]);
      if (f < 1) m._raf = requestAnimationFrame(step);
    };
    m._raf = requestAnimationFrame(step);
  }

  setRoute(unitId, pts, returning, reposition) {
    this.clearRoute(unitId);
    if (!pts || pts.length < 2) return;
    const color = cssVar(returning ? '--unit-returning' : reposition ? '--unit-available' : '--accent');
    const group = L.layerGroup();
    if (!returning && !reposition) group.addLayer(L.polyline(pts, { color, weight: 9, opacity: 0.35, className: 'route-glow', interactive: false }));
    const line = L.polyline(pts, { color, weight: returning || reposition ? 2 : 3, opacity: 0.95,
      dashArray: returning ? '6 8' : null, className: returning || reposition ? '' : 'route-flow', interactive: false });
    group.addLayer(line);
    group.addTo(this.map);
    const path = line.getElement && line.getElement();
    if (path && !returning && !reducedMotion()) {           // draw-on, then switch to the flowing dash
      const len = path.getTotalLength();
      path.classList.remove('route-flow');
      path.style.strokeDasharray = `${len}`;
      path.style.strokeDashoffset = `${len}`;
      path.getBoundingClientRect();
      path.style.transition = `stroke-dashoffset ${cssVar('--dur-route')} ease-out`;
      path.style.strokeDashoffset = '0';
      setTimeout(() => { path.style.transition = ''; path.style.strokeDasharray = ''; path.style.strokeDashoffset = ''; path.classList.add('route-flow'); }, 950);
    }
    this.routes.set(unitId, group);
  }

  clearRoute(unitId) { this.routes.get(unitId)?.remove(); this.routes.delete(unitId); }

  focusUnit(id) { const m = this.units.get(id); if (m) this.map.flyTo(m.getLatLng(), Math.max(this.map.getZoom(), 13), { duration: 0.6 }); }

  // ---------------------------------------------------------------- pick a point (quick report)
  pick(callback) {
    this.picking = callback;
    this.map.getContainer().classList.add('pick-mode');
    this.hint = document.createElement('div');
    this.hint.className = 'pick-hint';
    this.hint.textContent = 'CLICK THE MAP WHERE IT HAPPENED · ESC TO CANCEL';
    this.map.getContainer().parentElement.append(this.hint);
  }

  stopPick() {
    this.picking = null;
    this.map.getContainer().classList.remove('pick-mode');
    this.hint?.remove();
  }

  setTarget(latlng) {
    this.target?.remove();
    if (!latlng) { this.target = null; return; }
    this.target = L.marker(latlng, { icon: L.divIcon({ html: '<div class="target-ring"></div>', className: '', iconSize: [34, 34], iconAnchor: [17, 17] }), interactive: false }).addTo(this.map);
  }

  // ---------------------------------------------------------------- surge and coverage
  setSurge(c) {
    this.surge?.remove();
    if (!c) { this.surge = null; return; }
    const pts = c.hull.length >= 3 ? c.hull.map(p => [p.lat, p.lon]) : null;
    const color = cssVar('--prio-critical');
    this.surge = pts
      ? L.polygon(pts, { color, weight: 2, dashArray: '6 4', fillOpacity: 0.1 })
      : L.circle([c.centre.lat, c.centre.lon], { radius: c.radiusM, color, weight: 2, dashArray: '6 4', fillOpacity: 0.1 });
    this.surge.addTo(this.map).bindTooltip(`Surge ${c.id} · ${c.incidentIds.length} incidents`);
  }

  setHeat(cells, posts) {
    this.heat?.remove();
    if (!cells) { this.heat = null; return; }
    const max = Math.max(...cells.map(c => c.weight), 1e-9);
    const g = L.layerGroup();
    const half = 0.006;
    for (const c of cells) {
      g.addLayer(L.rectangle([[c.lat - half, c.lon - half], [c.lat + half, c.lon + half]], {
        stroke: false, fillColor: cssVar('--accent'), fillOpacity: 0.04 + 0.5 * (c.weight / max), interactive: false,
      }));
    }
    for (const p of posts || []) {
      g.addLayer(L.circle([p.lat, p.lon], { radius: 2500, color: cssVar('--unit-available'), weight: 1, fill: false, dashArray: '2 6', interactive: false }));
    }
    this.heat = g.addTo(this.map);
  }

  invalidate() { setTimeout(() => this.map.invalidateSize(), 50); }
}
