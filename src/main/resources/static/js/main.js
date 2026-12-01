// Live dashboard wiring: state, SSE stream, top bar, stats, filters, undo, alerts, shortcuts, views.
import { api, post, patch } from './api.js';
import { el, clock, dur, toast, announce, confirmDialog } from './util.js';
import { LiveMap, simClock } from './map.js';
import { QuickReport } from './quick.js';
import { Queue } from './queue.js';
import { Detail } from './detail.js';
import { InputPanel, loadScenarios } from './input.js';
import { prefs } from './prefs.js';
import { showGuide, maybeShowGuideOnStart } from './guide.js';
import { Tour } from './tour.js';
import * as stream from './stream.js';

const state = { incidents: new Map(), units: new Map(), resolved: [], sim: null, selected: null };
const pending = { moves: new Map(), resolves: new Map() };     // undoable actions waiting to be committed
const UNDO_MS = 5000;
const $ = (id) => document.getElementById(id);

const map = new LiveMap('map', {
  onSelect: (id) => select(id),
  onDrag: (id, lat, lon, from) => moveWithUndo(id, lat, lon, from),
  onUnit: (id) => followUnit(id),
  onContext: (ll) => quick.open({ lat: ll.lat, lon: ll.lng }),
});
const quick = new QuickReport(map, {
  onCreated: (i) => { upsertIncident(i); select(i.id); },
  openIncidents: () => [...state.incidents.values()],
  onOpenExisting: (id) => select(id),
});
$('fab-report').addEventListener('click', () => quick.open());
const queue = new Queue($('queue'), {
  onSelect: (id) => select(id),
  etaFor: (i) => firstEta(i),
  isResolving: (id) => pending.resolves.has(id),
  filters: () => ({ critical: prefs.get('queueCritical'), unassigned: prefs.get('queueUnassigned'), type: prefs.get('queueType') }),
});
const detail = new Detail($('detail'), { onChanged: () => refreshAll(), onResolve: (id) => resolveWithUndo(id), onClose: () => deselect() });
let previewMarker = null;
new InputPanel({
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
  const prev = state.incidents.get(i.id);
  if (i.status === 'RESOLVED') {
    if (prev) {
      state.resolved.unshift({ ...prev, ...i });
      state.resolved = state.resolved.filter((x, k, a) => a.findIndex(y => y.id === x.id) === k).slice(0, 10);
      renderResolved();
    }
    state.incidents.delete(i.id);
    pending.resolves.delete(i.id);
    map.removeIncident(i.id);
    if (state.selected === i.id) detail.refresh();
  } else {
    const merged = { ...(prev || {}), ...i };
    const move = pending.moves.get(i.id);                 // keep a dragged pin where the operator put it until committed
    if (move) { merged.lat = move.lat; merged.lon = move.lon; }
    state.incidents.set(i.id, merged);
    map.setIncident(merged);
    const becameCritical = i.priorityLabel === 'CRITICAL' && (!prev || prev.priorityLabel !== 'CRITICAL');
    if (!prev) announce(`New ${i.priorityLabel.toLowerCase()} ${i.type.toLowerCase()} at ${i.locationName}, score ${Math.round(i.priorityScore)}`, i.priorityLabel === 'CRITICAL');
    if (becameCritical) alertCritical(merged);
  }
  updateTitle();
  scheduleRender();
}

/** Route-dependent fields are replaced, never merged, so an arrived unit does not keep a stale route or ETA. */
const ROUTE_FIELDS = ['route', 'routeSource', 'routeEtaS', 'arriveAt', 'legStart'];
function upsertUnit(u) {
  if (u.mutualAid && u.status === 'UNAVAILABLE' && state.units.has(u.id)) {   // released after the surge
    state.units.delete(u.id); map.removeUnit(u.id); return;
  }
  const merged = { ...(state.units.get(u.id) || {}), ...u };
  for (const f of ROUTE_FIELDS) if (!(f in u)) delete merged[f];
  state.units.set(u.id, merged);
  map.setUnit(merged);
}

/** The soonest arrival among an incident's units that are still driving. */
function firstEta(i) {
  let best = null;
  const now = simClock.now();
  for (const id of i.units || []) {
    const u = state.units.get(id);
    if (!u || u.status !== 'EN_ROUTE' || u.arriveAt == null || u.incidentId !== i.id) continue;
    const ms = u.arriveAt - now;
    if (!best || ms < best.ms) best = { ms, unit: id };
  }
  return best;
}

let renderQueued = false;
function scheduleRender() {
  if (renderQueued) return;
  renderQueued = true;
  requestAnimationFrame(() => { renderQueued = false; render(); });
}

function render() {
  const all = [...state.incidents.values()];
  const shown = queue.render(all, simClock.now());
  $('queue-count').textContent = shown === all.length ? String(all.length) : `${shown} of ${all.length}`;
  setStat('st-open', state.incidents.size);
  renderUnits();
}

function renderUnits() {
  const list = [...state.units.values()].sort((a, b) => a.id.localeCompare(b.id));
  const avail = list.filter(u => u.status === 'AVAILABLE').length;
  setStat('st-units', `${avail} / ${list.length}`);
  $('units-count').textContent = `${avail} free`;
  const f = prefs.get('unitFilter');
  const shown = list.filter(u => f === 'all' || u.type === f || (f === 'busy' && u.status !== 'AVAILABLE') || (f === 'free' && u.status === 'AVAILABLE'));
  const now = simClock.now();
  $('units').replaceChildren(...shown.map(u => el('div', {
    class: `unit-row ${map.following === u.id ? 'following' : ''}`, tabindex: 0,
    title: map.following === u.id ? 'Following on the map; click to stop' : 'Click to follow on the map',
    onclick: () => followUnit(u.id), onkeydown: (e) => { if (e.key === 'Enter') followUnit(u.id); },
  },
    el('span', { class: 'mono' }, u.id),
    el('span', { class: 'muted' }, u.incidentId ? `→ #${u.incidentId}` : u.homeName,
      u.status === 'EN_ROUTE' && u.arriveAt ? el('span', { class: 'unit-eta mono' }, ` · ${dur(Math.max(0, u.arriveAt - now))}`) : null),
    el('span', { class: `ustat us-${u.status}` }, u.status.replace('_', ' ')))));
}

function renderResolved() {
  $('resolved-count').textContent = state.resolved.length;
  $('resolved').replaceChildren(...state.resolved.map(i => el('div', { class: 'resolved-row', tabindex: 0, onclick: () => select(i.id),
    onkeydown: (e) => { if (e.key === 'Enter') select(i.id); } },
    el('span', { class: 'mono' }, `#${i.id}`), el('span', {}, `${i.type.toLowerCase()} · ${i.locationName}`),
    el('span', { class: 'mono' }, i.resolvedAt ? clock(i.resolvedAt).slice(0, 5) : ''))));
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

function deselect() {
  state.selected = null;
  queue.select(null);
  map.select(null, false);
  for (const i of state.incidents.values()) map.setIncident(i);
  detail.show(null);
  $('side').classList.remove('open');
}

function followUnit(id) {
  if (map.following === id) { map.unfollow(); return; }
  const u = state.units.get(id);
  map.follow(id, () => renderUnits());
  if (u?.incidentId && state.incidents.has(u.incidentId)) { state.selected = u.incidentId; queue.select(u.incidentId); detail.show(u.incidentId); }
  renderUnits();
}

// ---------------------------------------------------------------- undoable actions
function moveWithUndo(id, lat, lon, from) {
  const prevMove = pending.moves.get(id);
  if (prevMove) clearTimeout(prevMove.timer);
  const timer = setTimeout(async () => {
    try {
      await patch(`/api/incidents/${id}`, { lat, lon });
      if (state.selected === id) detail.refresh();
    } catch (e) {
      toast('Correction failed', e.message, 'error');
      revertPin(id, from);
    } finally {
      pending.moves.delete(id);
    }
  }, UNDO_MS);
  pending.moves.set(id, { lat, lon, timer });
  toast(`Moving #${id}`, 'The new location is saved in 5 seconds and units are rerouted.', 'info', {
    duration: UNDO_MS, action: { label: 'Undo', onClick: () => { clearTimeout(timer); pending.moves.delete(id); revertPin(id, from); } },
  });
}

function revertPin(id, from) {
  const i = state.incidents.get(id);
  if (!i || !from) return;
  i.lat = from.lat; i.lon = from.lng;
  map.pins.get(id)?.setLatLng(from);
  map.setIncident(i);
}

function resolveWithUndo(id) {
  if (pending.resolves.has(id) || !state.incidents.has(id)) return;
  const timer = setTimeout(async () => {
    try { await post(`/api/incidents/${id}/resolve`); }
    catch (e) { toast('Resolve failed', e.message, 'error'); }
    finally { pending.resolves.delete(id); scheduleRender(); }
  }, UNDO_MS);
  pending.resolves.set(id, timer);
  scheduleRender();
  toast(`Resolving #${id}`, 'Units will be released in 5 seconds.', 'info', {
    duration: UNDO_MS, action: { label: 'Undo', onClick: () => { clearTimeout(timer); pending.resolves.delete(id); scheduleRender(); } },
  });
}

// ---------------------------------------------------------------- alerts
let audio;
function alertCritical(i) {
  if (!prefs.get('sound')) return;
  try {
    audio ||= new AudioContext();
    const t = audio.currentTime;
    for (const [k, f] of [[0, 880], [0.18, 660]]) {           // two short tones
      const o = audio.createOscillator(), g = audio.createGain();
      o.frequency.value = f;
      g.gain.setValueAtTime(0.0001, t + k);
      g.gain.exponentialRampToValueAtTime(0.25, t + k + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, t + k + 0.16);
      o.connect(g).connect(audio.destination);
      o.start(t + k); o.stop(t + k + 0.17);
    }
  } catch { /* audio is best-effort */ }
  toast('Critical incident', `#${i.id} ${i.type.toLowerCase()} at ${i.locationName}`, 'error');
}

function updateTitle() {
  const n = [...state.incidents.values()].filter(i => i.priorityLabel === 'CRITICAL').length;
  document.title = `${n ? `(${n} critical) ` : ''}Dispatch Copilot · Bengaluru`;
}

function setSound(on) {
  prefs.set('sound', on);
  $('sound').setAttribute('aria-pressed', String(on));
  $('sound').textContent = on ? 'Alerts on' : 'Alerts off';
  if (on) { audio ||= new AudioContext(); audio.resume?.(); }   // created during the click so the browser allows sound
}

// ---------------------------------------------------------------- SSE
function connect() {
  const live = $('live');
  stream.onState('open', () => { live.classList.remove('off'); $('live-text').textContent = 'LIVE'; refreshAll(); });
  stream.onState('error', () => { live.classList.add('off'); $('live-text').textContent = 'OFFLINE'; });
  const on = stream.on;
  on('incident.created', (i) => upsertIncident(i));
  on('incident.updated', (i) => { upsertIncident(i); if (i.id === state.selected) debounceDetail(); });
  on('unit.updated', (d) => {
    if (d.simNow) simClock.sync(d.simNow);
    for (const u of d.units) {
      if (d.moved) { const s = state.units.get(u.id); if (s) { s.lat = u.lat; s.lon = u.lon; map.moveUnit(u.id, u.lat, u.lon); } }
      else upsertUnit(u);
    }
    if (!d.moved) scheduleRender();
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
  on('coverage.updated', () => { if (prefs.get('heat')) loadHeat(); });
  on('sim.reset', () => {
    state.incidents.forEach((_, id) => map.removeIncident(id));
    state.incidents.clear();
    state.resolved = []; renderResolved();
    map.setSurge(null); $('surge').classList.add('hidden');
    refreshAll();
  });
  on('toast', (t) => toast('Scenario', t.text, t.level));
  stream.start();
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

let lastLoadError = 0;
async function refreshAll() {
  let incidents, units, sim;
  try {
    [incidents, units, sim] = await Promise.all([api('/api/incidents'), api('/api/units'), api('/api/sim/state')]);
  } catch (e) {
    if (Date.now() - lastLoadError > 20_000) toast('Could not load the live state', e.message, 'error', { duration: 9000 });
    lastLoadError = Date.now();
    return;
  }
  const ids = new Set(incidents.map(i => i.id));
  for (const id of [...state.incidents.keys()]) if (!ids.has(id)) { state.incidents.delete(id); map.removeIncident(id); }
  incidents.forEach(i => { state.incidents.set(i.id, i); map.setIncident(i); });
  const unitIds = new Set(units.map(u => u.id));
  for (const id of [...state.units.keys()]) if (!unitIds.has(id)) { state.units.delete(id); map.removeUnit(id); }
  units.forEach(upsertUnit);
  setSim(sim);
  updateTitle();
  render();
  refreshStats();
}

/** Updates a stat tile; numbers count up when the value changes. */
function setStat(id, value) {
  const e = $(id), old = e.textContent, v = String(value);
  if (old === v) return;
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
setInterval(() => { if (state.incidents.size || state.units.size) scheduleRender(); }, 1000);   // ages and ETA countdowns

// ---------------------------------------------------------------- controls
$('speed').addEventListener('input', (e) => { $('speed-v').textContent = `${e.target.value}x`; });
$('speed').addEventListener('change', (e) => post('/api/sim/speed', { speed: +e.target.value }));
$('pause').addEventListener('click', () => post(`/api/sim/${state.sim?.paused ? 'resume' : 'pause'}`).then(setSim));
$('reset').addEventListener('click', async () => {
  const ok = await confirmDialog('Reset the simulation?',
    'This clears every live incident, sends all units back to their stations, and restarts the clock at the start time '
    + 'and normal speed. The simulated history, benchmark results and your settings are kept.', 'Reset');
  if (!ok) return;
  $('reset').disabled = true;
  for (const t of pending.resolves.values()) clearTimeout(t);
  for (const m of pending.moves.values()) clearTimeout(m.timer);
  pending.resolves.clear(); pending.moves.clear();
  try {
    await post('/api/sim/reset');
  } catch (e) {
    toast('Reset failed', e.message, 'error');
    return;
  } finally {
    $('reset').disabled = false;
  }
  map.setSurge(null); $('surge').classList.add('hidden');
  state.resolved = []; renderResolved();
  deselect();
  await refreshAll();
  toast('Simulation reset', `Incidents cleared, units back at their stations, clock restarted at ${clock(state.sim.now).slice(0, 5)}.`);
});
$('run-demo').addEventListener('click', async () => {
  const name = $('scenario').value;
  const r = await post(`/api/scenarios/${name}/run`);
  toast('Scenario started', `${$('scenario').selectedOptions[0].textContent} · ${Math.round(r.durationMs / 1000)} s of calls`);
});
$('jump').addEventListener('change', async (e) => {
  const v = e.target.value;
  e.target.value = '';
  if (!v) return;
  setMenu(false);
  const [hour, minute] = v.split(':').map(Number);
  try {
    const r = await post('/api/sim/time', { hour, minute });
    setSim(r);
    toast('Clock moved forward', `Skipped ${dur(r.skippedMs)} to ${clock(r.now).slice(0, 5)} · ${r.traffic.toLowerCase()} traffic`);
    refreshAll();
  } catch (err) { toast('Could not change the time', err.message, 'error'); }
});

async function loadHeat() {
  const c = await api('/api/coverage');
  map.setHeat(c.cells, c.posts);
  $('cov-pct').textContent = c.coverage == null ? '-' : `${Math.round(c.coverage * 100)}%`;
}
function setHeat(on) {
  prefs.set('heat', on);
  $('toggle-heat').setAttribute('aria-pressed', String(on));
  $('heat-legend').classList.toggle('hidden', !on);
  if (on) loadHeat(); else map.setHeat(null);
}
function setLayer(key, button, on) {
  prefs.set(key, on);
  $(button).setAttribute('aria-pressed', String(on));
  map.setLayers({ [key]: on });
}
function setTheme(t) {
  prefs.set('theme', t);
  if (t === 'light') document.documentElement.dataset.theme = 'light'; else delete document.documentElement.dataset.theme;
  $('theme').textContent = t === 'light' ? 'Dark' : 'Light';
  map.restyle([...state.incidents.values()], [...state.units.values()]);
  if (prefs.get('heat')) loadHeat();
}
function setQueueFilter(key, value) { prefs.set(key, value); syncFilterButtons(); scheduleRender(); }
function syncFilterButtons() {
  $('f-critical').setAttribute('aria-pressed', String(prefs.get('queueCritical')));
  $('f-unassigned').setAttribute('aria-pressed', String(prefs.get('queueUnassigned')));
  $('f-type').value = prefs.get('queueType');
}

$('toggle-heat').addEventListener('click', () => setHeat(!prefs.get('heat')));
$('toggle-routes').addEventListener('click', () => setLayer('routes', 'toggle-routes', !prefs.get('routes')));
$('toggle-circles').addEventListener('click', () => setLayer('circles', 'toggle-circles', !prefs.get('circles')));
$('fit-all').addEventListener('click', () => map.fitAll());
$('f-critical').addEventListener('click', () => setQueueFilter('queueCritical', !prefs.get('queueCritical')));
$('f-unassigned').addEventListener('click', () => setQueueFilter('queueUnassigned', !prefs.get('queueUnassigned')));
$('f-type').addEventListener('change', (e) => setQueueFilter('queueType', e.target.value));
$('unit-filter').addEventListener('change', (e) => { prefs.set('unitFilter', e.target.value); renderUnits(); });
$('sound').addEventListener('click', () => setSound(!prefs.get('sound')));
$('theme').addEventListener('click', () => setTheme(prefs.get('theme') === 'light' ? 'dark' : 'light'));
$('toggle-queue').addEventListener('click', () => $('queue-panel').classList.toggle('open'));
$('toggle-side').addEventListener('click', () => $('side').classList.toggle('open'));
$('help').addEventListener('click', showGuide);

// settings menu
function setMenu(open) {
  $('settings-panel').classList.toggle('hidden', !open);
  $('settings-btn').setAttribute('aria-expanded', String(open));
}
$('settings-btn').addEventListener('click', (e) => { e.stopPropagation(); setMenu($('settings-panel').classList.contains('hidden')); });
document.addEventListener('click', (e) => { if (!$('settings-menu').contains(e.target)) setMenu(false); });

// guided demo
const tour = new Tour({
  showView: (v) => showView(v), select: (id) => select(id), deselect: () => deselect(),
  state: () => state, quickOpen: (p) => quick.open(p),
});
const startTour = () => { setMenu(false); document.querySelector('.modal')?.remove(); tour.start(); };
$('start-tour').addEventListener('click', startTour);
document.addEventListener('start-tour', startTour);
document.addEventListener('show-view', (e) => showView(e.detail));
$('open-guide').addEventListener('click', showGuide);

// restore remembered settings
syncFilterButtons();
$('unit-filter').value = prefs.get('unitFilter');
$('voice').value = prefs.get('voice') || 'auto';
$('voice').addEventListener('change', (e) => { prefs.set('voice', e.target.value); setMenu(false); });
document.addEventListener('voice-engine-changed', () => { $('voice').value = prefs.get('voice'); });
setLayer('routes', 'toggle-routes', prefs.get('routes'));
setLayer('circles', 'toggle-circles', prefs.get('circles'));
$('sound').setAttribute('aria-pressed', String(prefs.get('sound')));
$('sound').textContent = prefs.get('sound') ? 'Alerts on' : 'Alerts off';
$('theme').textContent = prefs.get('theme') === 'light' ? 'Dark' : 'Light';
if (prefs.get('heat')) setHeat(true);

document.addEventListener('keydown', (e) => {
  const typing = ['TEXTAREA', 'INPUT', 'SELECT'].includes(document.activeElement.tagName);
  if (e.key === 'Escape') {
    if (map.picking) { map.stopPick(); quick.open(); return; }
    const modal = document.querySelector('.modal');
    if (modal) { modal.remove(); return; }
    if (!$('settings-panel').classList.contains('hidden')) { setMenu(false); return; }
    if (typing) { document.activeElement.blur(); return; }
    if (map.following) { map.unfollow(); return; }
    if (state.selected != null) deselect();
    return;
  }
  if (typing || document.querySelector('.modal')) return;
  const ids = queue.ids();
  const at = ids.indexOf(state.selected);
  switch (e.key) {
    case '/': e.preventDefault(); $('msg').focus(); break;
    case 'j': if (ids.length) select(ids[Math.min(ids.length - 1, at + 1)]); break;
    case 'k': if (ids.length) select(ids[Math.max(0, at - 1)]); break;
    case 'r': if (state.selected != null) resolveWithUndo(state.selected); break;
    case ' ': e.preventDefault(); $('pause').click(); break;
    case 'm': $('mic').click(); break;
    case 'n': e.preventDefault(); quick.open(); break;
    case '?': showGuide(); break;
    case '1': case '2': case '3': case '4': case '5': case '6':
      showView(['live', 'benchmark', 'models', 'replay', 'history', 'about'][+e.key - 1]); break;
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
document.addEventListener('open-incident', (e) => { showView('live'); select(e.detail); });

api('/api/health').then(h => { $('health').textContent = `extractor ${h.extractor.active} · routing ${h.routing.backends.join('→')} · ${h.assignmentStrategy} · ${h.database.dialect}`; });
loadScenarios($('scenario'));
connect();
maybeShowGuideOnStart();
