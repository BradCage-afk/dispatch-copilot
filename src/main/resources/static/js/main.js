// Live dashboard wiring: state, SSE stream, top bar, stats, shortcuts, views.
import { api, post, patch } from './api.js';
import { el, clock, dur, toast, announce, PRIO } from './util.js';
import { LiveMap, simClock } from './map.js';
import { QuickReport } from './quick.js';
import { Queue } from './queue.js';
import { Detail } from './detail.js';
import { InputPanel, loadScenarios } from './input.js';

const state = { incidents: new Map(), units: new Map(), sim: null, selected: null };
const $ = (id) => document.getElementById(id);

const map = new LiveMap('map', {
  onSelect: (id) => select(id),
  onDrag: async (id, lat, lon) => {
    try { await patch(`/api/incidents/${id}`, { lat, lon }); toast('Location corrected', `#${id} moved; correction logged`); detail.refresh(); }
    catch (e) { toast('Correction failed', e.message, 'error'); }
  },
  onUnit: (id) => { const u = state.units.get(id); if (u?.incidentId) select(u.incidentId); },
  onContext: (ll) => quick.open({ lat: ll.lat, lon: ll.lng }),
});
const quick = new QuickReport(map, { onCreated: (i) => { upsertIncident(i); select(i.id); } });
document.getElementById('fab-report').addEventListener('click', () => quick.open());
const queue = new Queue($('queue'), { onSelect: (id) => select(id) });
const detail = new Detail($('detail'), { onChanged: () => refreshAll() });
let previewMarker = null;
const input = new InputPanel({
  onPreview: (p) => {
    previewMarker?.remove(); previewMarker = null;
    if (p && p.location && p.location.confidence > 0.1) {
      previewMarker = L.circleMarker([p.location.point.lat, p.location.point.lon], { radius: 9, dashArray: '3 3', color: getComputedStyle(document.documentElement).getPropertyValue('--accent'), fillOpacity: 0.15 }).addTo(map.map);
      map.map.panTo([p.location.point.lat, p.location.point.lon], { animate: true });
    }
  },
  onCommitted: (r) => { if (r.incident) { upsertIncident(r.incident); select(r.incident.id); } },
});

// ---------------------------------------------------------------- state updates
function upsertIncident(i) {
  const isNew = !state.incidents.has(i.id);
  if (i.status === 'RESOLVED') {
    state.incidents.delete(i.id);
    map.removeIncident(i.id);
    if (state.selected === i.id) detail.refresh();
  } else {
    state.incidents.set(i.id, { ...(state.incidents.get(i.id) || {}), ...i });
    map.setIncident(state.incidents.get(i.id));
    if (isNew) announce(`New ${i.priorityLabel.toLowerCase()} ${i.type.toLowerCase()} at ${i.locationName}, score ${Math.round(i.priorityScore)}`, i.priorityLabel === 'CRITICAL');
  }
  scheduleRender();
}

function upsertUnit(u) {
  if (u.mutualAid && u.status === 'UNAVAILABLE' && state.units.has(u.id)) {   // released after the surge
    state.units.delete(u.id); map.removeUnit(u.id); return;
  }
  const prev = state.units.get(u.id) || {};
  const merged = { ...prev, ...u };
  if (u.status === 'AVAILABLE' && !u.route) { delete merged.route; }
  state.units.set(u.id, merged);
  map.setUnit(merged);
}

let renderQueued = false;
function scheduleRender() {
  if (renderQueued) return;
  renderQueued = true;
  requestAnimationFrame(() => { renderQueued = false; render(); });
}

function render() {
  const now = state.sim?.now || Date.now();
  queue.render([...state.incidents.values()], now);
  $('queue-count').textContent = state.incidents.size;
  setStat('st-open', state.incidents.size);
  renderUnits();
}

function renderUnits() {
  const list = [...state.units.values()].sort((a, b) => a.id.localeCompare(b.id));
  const avail = list.filter(u => u.status === 'AVAILABLE').length;
  setStat('st-units', `${avail} / ${list.length}`);
  $('units-count').textContent = `${avail} free`;
  $('units').replaceChildren(...list.map(u => el('div', { class: 'unit-row', onclick: () => { map.focusUnit(u.id); if (u.incidentId) select(u.incidentId); } },
    el('span', { class: 'mono' }, u.id),
    el('span', { class: 'muted' }, u.incidentId ? `→ #${u.incidentId}` : u.homeName),
    el('span', { class: `ustat us-${u.status}` }, u.status.replace('_', ' ')))));
}

function select(id) {
  state.selected = id;
  queue.select(id);
  map.select(id);
  const i = state.incidents.get(id);
  if (i) map.setIncident(i);
  detail.show(id);
  $('side').classList.add('open');
}

// ---------------------------------------------------------------- SSE
function connect() {
  const es = new EventSource('/api/stream');
  const live = $('live');
  es.onopen = () => { live.classList.remove('off'); $('live-text').textContent = 'LIVE'; refreshAll(); };
  es.onerror = () => { live.classList.add('off'); $('live-text').textContent = 'OFFLINE'; };
  const on = (name, fn) => es.addEventListener(name, (e) => fn(JSON.parse(e.data)));
  on('incident.created', (i) => upsertIncident(i));
  on('incident.updated', (i) => { upsertIncident(i); if (i.id === state.selected) debounceDetail(); });
  on('unit.updated', (d) => {
    if (d.simNow) simClock.sync(d.simNow);
    for (const u of d.units) {
      if (d.moved) { const s = state.units.get(u.id); if (s) { s.lat = u.lat; s.lon = u.lon; map.moveUnit(u.id, u.lat, u.lon); } }
      else upsertUnit(u);
    }
    if (!d.moved) renderUnits();
  });
  on('assignment.created', (a) => { if (a.incidentId === state.selected) debounceDetail(); });
  on('sim.state', (s) => setSim(s));
  on('surge.detected', (c) => {
    map.setSurge(c);
    const b = $('surge');
    b.textContent = `⚠ SURGE: ${c.incidentIds.length} incidents within ${(c.radiusM / 1000).toFixed(1)} km around ${c.areaName} · priorities escalated · mutual aid requested`;
    b.classList.remove('hidden');
    announce(`Surge detected around ${c.areaName}`, true);
  });
  on('surge.ended', () => { map.setSurge(null); $('surge').classList.add('hidden'); });
  on('coverage.updated', () => { if (heatOn) loadHeat(); });
  on('sim.reset', () => { state.incidents.forEach((_, id) => map.removeIncident(id)); state.incidents.clear(); refreshAll(); });
  on('toast', (t) => toast('Scenario', t.text, t.level));
}

let detailTimer;
function debounceDetail() { clearTimeout(detailTimer); detailTimer = setTimeout(() => detail.refresh(), 250); }

function setSim(s) {
  state.sim = s;
  simClock.sync(s.now, s.speed, s.paused);
  $('clock').textContent = clock(s.now);
  $('traffic').textContent = s.traffic;
  $('pause').textContent = s.paused ? 'Resume' : 'Pause';
  if (document.activeElement !== $('speed')) { $('speed').value = s.speed; $('speed-v').textContent = `${s.speed}x`; }
}

async function refreshAll() {
  const [incidents, units, sim] = await Promise.all([api('/api/incidents'), api('/api/units'), api('/api/sim/state')]);
  const ids = new Set(incidents.map(i => i.id));
  for (const id of [...state.incidents.keys()]) if (!ids.has(id)) { state.incidents.delete(id); map.removeIncident(id); }
  incidents.forEach(i => { state.incidents.set(i.id, i); map.setIncident(i); });
  const unitIds = new Set(units.map(u => u.id));
  for (const id of [...state.units.keys()]) if (!unitIds.has(id)) { state.units.delete(id); map.removeUnit(id); }
  units.forEach(upsertUnit);
  setSim(sim);
  render();
  refreshStats();
}

/** Updates a stat tile; numbers count up and the tile flashes when the value changes. */
function setStat(id, value) {
  const e = $(id), old = e.textContent, v = String(value);
  if (old === v) return;
  e.classList.remove('bump'); void e.offsetWidth; e.classList.add('bump');
  const from = parseFloat(old), to = parseFloat(v);
  if (!isNaN(from) && !isNaN(to) && String(to) === v && !matchMedia('(prefers-reduced-motion: reduce)').matches) {
    const t0 = performance.now();
    const step = (t) => { const f = Math.min(1, (t - t0) / 400); e.textContent = String(Math.round(from + (to - from) * f)); if (f < 1) requestAnimationFrame(step); };
    requestAnimationFrame(step);
  } else e.textContent = v;
}

async function refreshStats() {
  try {
    const s = await api('/api/analytics/summary');
    setStat('st-resp', dur(s.liveAvgResponseMs));
    setStat('st-msgs', s.messages);
  } catch { /* ignore */ }
}
setInterval(refreshStats, 4000);
setInterval(() => { if (state.incidents.size) scheduleRender(); }, 1000);   // age timers

// ---------------------------------------------------------------- controls
$('speed').addEventListener('input', (e) => { $('speed-v').textContent = `${e.target.value}x`; });
$('speed').addEventListener('change', (e) => post('/api/sim/speed', { speed: +e.target.value }));
$('pause').addEventListener('click', () => post(`/api/sim/${state.sim?.paused ? 'resume' : 'pause'}`).then(setSim));
$('reset').addEventListener('click', async () => {
  if (!confirm('Clear all live incidents and send every unit back to its station?')) return;
  try {
    await post('/api/sim/reset');
  } catch (e) {
    toast('Reset failed', e.message, 'error');
    return;
  }
  map.setSurge(null); $('surge').classList.add('hidden');
  select(null);
  await refreshAll();
  toast('Simulation reset', 'Live incidents cleared; every unit is back at its station');
});
$('run-demo').addEventListener('click', async () => {
  const name = $('scenario').value;
  const r = await post(`/api/scenarios/${name}/run`);
  toast('Scenario started', `${$('scenario').selectedOptions[0].textContent} · ${Math.round(r.durationMs / 1000)} s of calls`);
});
let heatOn = false;
async function loadHeat() {
  const c = await api('/api/coverage');
  map.setHeat(c.cells, c.posts);
  $('cov-pct').textContent = c.coverage == null ? '-' : `${Math.round(c.coverage * 100)}%`;
}
$('toggle-heat').addEventListener('click', async (e) => {
  heatOn = !heatOn;
  e.target.setAttribute('aria-pressed', String(heatOn));
  $('heat-legend').classList.toggle('hidden', !heatOn);
  if (heatOn) loadHeat(); else map.setHeat(null);
});
$('toggle-queue').addEventListener('click', () => $('queue-panel').classList.toggle('open'));
$('toggle-side').addEventListener('click', () => $('side').classList.toggle('open'));
$('help').addEventListener('click', showHelp);

function showHelp() {
  const keys = [['n', 'report an emergency (quick form)'], ['right-click map', 'report an emergency at that spot'], ['/', 'focus the message box'], ['Enter', 'send the report'], ['j / k', 'next / previous incident'],
    ['r', 'resolve the selected incident'], ['Space', 'pause or resume the simulation'], ['1-4', 'switch views'],
    ['m', 'toggle the microphone'], ['?', 'this help'], ['Esc', 'close']];
  const m = el('div', { class: 'modal', onclick: (e) => { if (e.target === m) m.remove(); } },
    el('div', { role: 'dialog', 'aria-label': 'Keyboard shortcuts' }, el('h2', { style: 'margin-top:0' }, 'Keyboard shortcuts'),
      el('table', {}, keys.map(([k, v]) => el('tr', {}, el('td', {}, el('kbd', {}, k)), el('td', {}, v)))),
      el('button', { class: 'btn', style: 'margin-top:var(--sp-4)', onclick: () => m.remove() }, 'Close')));
  document.body.append(m);
}

document.addEventListener('keydown', (e) => {
  const typing = ['TEXTAREA', 'INPUT', 'SELECT'].includes(document.activeElement.tagName);
  if (e.key === 'Escape') { if (map.picking) { map.stopPick(); quick.open(); return; } document.querySelector('.modal')?.remove(); document.activeElement.blur(); return; }
  if (typing) return;
  const ids = queue.ids();
  const at = ids.indexOf(state.selected);
  switch (e.key) {
    case '/': e.preventDefault(); $('msg').focus(); break;
    case 'j': if (ids.length) select(ids[Math.min(ids.length - 1, at + 1)]); break;
    case 'k': if (ids.length) select(ids[Math.max(0, at - 1)]); break;
    case 'r': if (state.selected != null) post(`/api/incidents/${state.selected}/resolve`).catch(() => {}); break;
    case ' ': e.preventDefault(); $('pause').click(); break;
    case 'm': $('mic').click(); break;
    case 'n': e.preventDefault(); quick.open(); break;
    case '?': showHelp(); break;
    case '1': case '2': case '3': case '4': showView(['live', 'benchmark', 'models', 'replay'][+e.key - 1]); break;
  }
});

// ---------------------------------------------------------------- views
const loaded = {};
async function showView(name) {
  document.querySelectorAll('.tab').forEach(t => t.setAttribute('aria-selected', String(t.dataset.view === name)));
  document.querySelectorAll('main.view').forEach(v => v.classList.toggle('hidden', v.id !== `view-${name}`));
  $('input-panel').classList.toggle('hidden', name !== 'live');
  $('samples').classList.toggle('hidden', name !== 'live');
  if (name === 'live') { map.invalidate(); return; }
  if (!loaded[name]) {
    const mod = await import(`./views/${name}.js`);
    loaded[name] = mod;
    await mod.mount($(`view-${name}`));
  } else loaded[name].shown?.();
}
document.querySelectorAll('.tab').forEach(t => t.addEventListener('click', () => showView(t.dataset.view)));

api('/api/health').then(h => { $('health').textContent = `extractor ${h.extractor.active} · routing ${h.routing.backends.join('→')} · ${h.assignmentStrategy} · ${h.database.dialect}`; });
loadScenarios($('scenario'));
connect();
