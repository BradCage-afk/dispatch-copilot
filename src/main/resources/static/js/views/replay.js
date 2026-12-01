// Time-machine replay: rebuilds any past period from incident_events and unit position snapshots.
import { api } from '../api.js';
import { el, clock, hhmm, toast } from '../util.js';
import { LiveMap } from '../map.js';

const KIND_VAR = { CREATED: '--prio-high', ASSIGNED: '--unit-enroute', ARRIVED: '--unit-onscene', RESOLVED: '--unit-available',
  PREEMPTED: '--prio-critical', SURGE: '--prio-critical', REPORT_LINKED: '--text-muted', CORRECTED: '--accent' };
let R;

export async function mount(root) {
  root.replaceChildren(el('div', { class: 'replay-view' },
    el('div', { class: 'live-view', style: 'grid-template-columns: 1fr 340px' },
      el('div', { class: 'map-wrap' }, el('div', { id: 'r-map', style: 'height:100%' })),
      el('section', { class: 'panel side', style: 'position:static;transform:none' },
        el('header', {}, el('span', { class: 'label' }, 'Event log'), el('span', { class: 'spacer' }), el('span', { class: 'chip mono', id: 'r-count' }, '-')),
        el('div', { class: 'scroll', id: 'r-log' }))),
    el('div', {},
      el('div', { class: 'ticks', id: 'r-ticks', style: 'margin: 0 var(--sp-4)' }),
      el('div', { class: 'scrubber' },
        el('button', { class: 'btn small', id: 'r-play', onclick: toggle }, 'Play'),
        el('button', { class: 'btn small', title: 'Previous event', onclick: () => jump(-1) }, '‹ Prev'),
        el('button', { class: 'btn small', title: 'Next event', onclick: () => jump(1) }, 'Next ›'),
        el('input', { type: 'range', id: 'r-pos', min: 0, max: 1000, value: 0, 'aria-label': 'Replay position', oninput: (e) => seek(+e.target.value / 1000) }),
        el('div', { style: 'display:flex;gap:var(--sp-2);align-items:center' },
          el('span', { class: 'mono', id: 'r-clock' }, '--:--:--'),
          el('select', { id: 'r-speed', 'aria-label': 'Replay speed' }, ['30', '60', '120', '300'].map(v => el('option', { value: v, selected: v === '60' }, `${v}x`))),
          el('select', { id: 'r-window', 'aria-label': 'Window', onchange: load },
            [['1', 'last 1 h'], ['3', 'last 3 h'], ['6', 'last 6 h'], ['12', 'last 12 h']].map(([v, l]) => el('option', { value: v, selected: v === '3' }, l))),
          el('button', { class: 'btn small', onclick: load }, 'Reload'))))));
  R = { map: new LiveMap('r-map', { zoom: 12 }), t: 0, playing: false };
  await load();
}

export function shown() { R.map.invalidate(); }

function unitType(id) {
  return id.startsWith('AMB') ? 'AMBULANCE' : id.startsWith('FIRE') ? 'FIRE_ENGINE' : id.startsWith('BIKE') ? 'BIKE_AMBULANCE'
    : id.startsWith('RESC') ? 'RESCUE_TEAM' : 'POLICE';
}

async function load() {
  const range = await api('/api/replay/range');
  if (range.from == null) {
    document.getElementById('r-log').replaceChildren(el('div', { class: 'empty' }, 'Nothing to replay yet. Run a demo scenario on the Live tab first.'));
    return;
  }
  const hours = +document.getElementById('r-window').value;
  const to = range.to, from = Math.max(range.from, to - hours * 3_600_000);
  try {
    const d = await api(`/api/replay?from=${from}&to=${to}`);
    R.d = d;
    R.units = new Map();
    for (const [at, id, lat, lon, status] of d.snapshots) {
      if (!R.units.has(id)) R.units.set(id, []);
      R.units.get(id).push({ at, lat, lon, status });
    }
    R.labels = new Map();
    for (const e of d.events) {
      const m = e.kind === 'CREATED' && /\((CRITICAL|HIGH|MEDIUM|LOW)\)/.exec(e.detail);
      if (m) R.labels.set(e.incidentId, m[1]);
    }
    document.getElementById('r-count').textContent = `${d.events.length} events`;
    const ticks = document.getElementById('r-ticks');
    ticks.replaceChildren(...d.events.filter(e => KIND_VAR[e.kind]).map(e =>
      el('i', { style: `left:${(100 * (e.at - d.from) / (d.to - d.from)).toFixed(2)}%;--c:var(${KIND_VAR[e.kind]})`, title: `${clock(e.at)} ${e.kind}` })));
    seek(0);
  } catch (e) { toast('Replay', e.message, 'error'); }
}

function seek(f) {
  if (!R.d) return;
  R.t = R.d.from + f * (R.d.to - R.d.from);
  document.getElementById('r-pos').value = Math.round(f * 1000);
  draw();
}

function draw() {
  const { d, t, map } = R;
  document.getElementById('r-clock').textContent = clock(t);
  // incidents: status from the events up to t
  const status = new Map();
  for (const e of d.events) {
    if (e.at > t) break;
    const s = { CREATED: 'NEW', ASSIGNED: 'ASSIGNED', UNITS_EN_ROUTE: 'UNITS_EN_ROUTE', ARRIVED: 'ON_SCENE', RESOLVED: 'RESOLVED' }[e.kind];
    if (s) status.set(e.incidentId, s);
  }
  const visible = new Set();
  for (const i of d.incidents) {
    const s = status.get(i.id);
    if (!s || s === 'RESOLVED') continue;
    visible.add(i.id);
    map.setIncident({ ...i, status: s, priorityLabel: R.labels.get(i.id) || i.priorityLabel });
  }
  for (const id of [...map.pins.keys()]) if (!visible.has(id)) map.removeIncident(id);
  // units: interpolate between the snapshots around t
  for (const [id, snaps] of R.units) {
    let k = snaps.findIndex(s => s.at > t);
    if (k === -1) k = snaps.length;
    const a = snaps[Math.max(0, k - 1)], b = snaps[Math.min(snaps.length - 1, k)];
    const f = b.at === a.at ? 0 : Math.max(0, Math.min(1, (t - a.at) / (b.at - a.at)));
    const lat = a.lat + (b.lat - a.lat) * f, lon = a.lon + (b.lon - a.lon) * f;
    if (!map.units.has(id)) map.setUnit({ id, type: unitType(id), status: a.status, lat, lon, mutualAid: id.startsWith('MA') });
    else { map.setUnit({ id, type: unitType(id), status: a.status, lat: map.units.get(id).getLatLng().lat, lon: map.units.get(id).getLatLng().lng }); map.moveUnit(id, lat, lon, 1); }
  }
  // event log: the most recent 40 events up to t
  const past = d.events.filter(e => e.at <= t).slice(-40).reverse();
  document.getElementById('r-log').replaceChildren(el('ol', { class: 'timeline', style: 'margin:var(--sp-3) var(--sp-4)' },
    past.map(e => el('li', {}, el('span', { class: 't' }, hhmm(e.at)), el('b', {}, `#${e.incidentId} ${e.kind.replaceAll('_', ' ')}`), ' ', e.detail))));
}

function toggle() {
  R.playing = !R.playing;
  document.getElementById('r-play').textContent = R.playing ? 'Pause' : 'Play';
  if (!R.playing) return;
  let last = performance.now();
  const step = (now) => {
    if (!R.playing || !R.d) return;
    const speed = +document.getElementById('r-speed').value;
    R.t = Math.min(R.d.to, R.t + (now - last) * speed);
    last = now;
    document.getElementById('r-pos').value = Math.round(1000 * (R.t - R.d.from) / (R.d.to - R.d.from));
    draw();
    if (R.t >= R.d.to) { R.playing = false; document.getElementById('r-play').textContent = 'Play'; return; }
    setTimeout(() => requestAnimationFrame(step), 120);
  };
  requestAnimationFrame(step);
}

function jump(dir) {
  if (!R.d) return;
  const evs = R.d.events;
  const e = dir > 0 ? evs.find(x => x.at > R.t + 1) : [...evs].reverse().find(x => x.at < R.t - 1);
  if (e) seek((e.at - R.d.from) / (R.d.to - R.d.from));
}
