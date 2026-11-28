// Benchmark view: baseline and optimized run side by side (live mini maps + running metrics),
// then the pooled results table and per-metric bar charts for all four variants.
import { api, post } from '../api.js';
import { el, cssVar, toast } from '../util.js';
import { lineChart, barRows } from '../charts.js';

const VARIANTS = ['baseline', 'greedy', 'optimized', 'optimized+prepos'];
const NAMES = { baseline: 'Nearest free (baseline)', greedy: 'Priority greedy', optimized: 'Hungarian batch', 'optimized+prepos': 'Hungarian + pre-positioning' };
const color = (v) => cssVar(`--series-${VARIANTS.indexOf(v) + 1}`);
const ROWS = [
  ['mean response (min)', 'lower', (v) => `${v.toFixed(1)} min`],
  ['p95 response (min)', 'lower', (v) => `${v.toFixed(1)} min`],
  ['critical mean (min)', 'lower', (v) => `${v.toFixed(1)} min`],
  ['critical p95 (min)', 'lower', (v) => `${v.toFixed(1)} min`],
  ['within target (%)', 'higher', (v) => `${v.toFixed(1)}%`],
  ['critical within target (%)', 'higher', (v) => `${v.toFixed(1)}%`],
  ['unit utilization (%)', null, (v) => `${v.toFixed(1)}%`],
  ['delayed (>2x target)', 'lower', (v) => `${v}`],
  ['unserved', 'lower', (v) => `${v}`],
  ['preemptions', null, (v) => `${v}`],
  ['served', null, (v) => `${v}`],
];

let state;

export async function mount(root) {
  state = { progress: { baseline: [], optimized: [] }, maps: {} };
  root.replaceChildren(el('div', { class: 'page' },
    el('div', {},
      el('h1', {}, 'Benchmark: same calls, different dispatch brains'),
      el('p', { class: 'muted' }, 'Every variant replays the identical seeded stream of simulated calls (time-of-day and spatial patterns, plus a flood surge in Bellandur) with the same 12 units and offline road-graph routing. Results are pooled over several seeds and stored in benchmark_results.')),
    el('div', { class: 'box', style: 'display:flex;gap:var(--sp-3);align-items:center;flex-wrap:wrap' },
      field('Incidents', 'b-n', 500), field('Hours', 'b-h', 120), field('Seed', 'b-seed', 2026), field('Replications', 'b-reps', 3),
      el('button', { class: 'btn primary', id: 'b-run', onclick: run }, 'Run benchmark'),
      el('span', { class: 'muted', id: 'b-status' }, '')),
    el('div', { class: 'grid2' }, side('baseline'), side('optimized')),
    el('div', { class: 'box' },
      el('div', { class: 'legend', id: 'b-legend' }),
      el('div', { id: 'b-line', style: 'margin-top:var(--sp-3)' })),
    el('div', { class: 'box', id: 'b-results' }, el('div', { class: 'muted' }, 'No results yet. Run the benchmark, or wait for the stored result to load.'))));
  legend(['baseline', 'optimized']);
  for (const v of ['baseline', 'optimized']) {
    const m = L.map(`b-map-${v}`, { zoomControl: false, attributionControl: false, dragging: false, scrollWheelZoom: false }).setView([12.965, 77.62], 11);
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 14 }).addTo(m);
    state.maps[v] = { map: m, layer: L.layerGroup().addTo(m) };
  }
  drawLine();
  subscribe();
  try {
    const latest = await api('/api/benchmarks/latest');
    if (latest.table) renderStored(latest);
  } catch { /* none yet */ }
  const st = await api('/api/benchmarks/status');
  if (st.running) setStatus('A benchmark is running…');
}

export function shown() { for (const v in state.maps) state.maps[v].map.invalidateSize(); drawLine(); }

function field(label, id, value) {
  return el('label', { class: 'label', style: 'display:flex;gap:var(--sp-2);align-items:center' }, label,
    el('input', { id, type: 'number', value, style: 'width:80px;min-height:32px;background:var(--surface-2);border:1px solid var(--border-strong);border-radius:var(--r-md);padding:0 var(--sp-2)' }));
}

function side(v) {
  return el('div', { class: 'box' },
    el('div', { style: 'display:flex;align-items:center;gap:var(--sp-2);margin-bottom:var(--sp-2)' },
      el('span', { class: 'swatch', style: `--c:${color(v)}` }), el('b', {}, NAMES[v]),
      el('span', { class: 'spacer' }), el('span', { class: 'chip mono', id: `b-hour-${v}` }, 'hour -')),
    el('div', { class: 'bench-map', id: `b-map-${v}` }),
    el('div', { class: 'tiles', style: 'margin-top:var(--sp-2)' },
      tile('Served', `b-served-${v}`), tile('Mean response', `b-mean-${v}`), tile('Critical mean', `b-crit-${v}`),
      tile('Units busy', `b-busy-${v}`)));
}

function tile(label, id) { return el('div', { class: 'tile' }, el('div', { class: 'label' }, label), el('div', { class: 'v', id }, '-')); }

function legend(vs) {
  document.getElementById('b-legend').replaceChildren(el('span', { class: 'label' }, 'Running mean response time'),
    ...vs.map(v => el('span', {}, el('i', { style: `--c:${color(v)}` }), NAMES[v])));
}

function drawLine() {
  const root = document.getElementById('b-line');
  if (!root || !state) return;
  const series = ['baseline', 'optimized'].map(v => ({ name: NAMES[v].split(' (')[0], color: color(v), points: state.progress[v].map(p => [p.hour, p.meanResponseMin]) }));
  const hours = Math.max(...['baseline', 'optimized'].map(v => state.progress[v].at(-1)?.hours || 0), 24);
  lineChart(root, series, { xLabel: 'simulated hour', yLabel: 'mean response (min)', xMax: hours, fmtX: (x) => Math.round(x), fmtY: (y) => y.toFixed(1) });
}

let subscribed = false;
function subscribe() {
  if (subscribed) return;
  subscribed = true;
  const es = new EventSource('/api/stream');
  es.addEventListener('benchmark.progress', (e) => {
    const p = JSON.parse(e.data);
    if (!state.progress[p.variant]) return;
    state.progress[p.variant].push(p);
    const busy = p.units.filter(u => u[2] === 1).length;
    document.getElementById(`b-hour-${p.variant}`).textContent = `hour ${Math.round(p.hour)} / ${p.hours}`;
    document.getElementById(`b-served-${p.variant}`).textContent = p.served;
    document.getElementById(`b-mean-${p.variant}`).textContent = `${p.meanResponseMin.toFixed(1)}m`;
    document.getElementById(`b-crit-${p.variant}`).textContent = p.meanCriticalMin ? `${p.meanCriticalMin.toFixed(1)}m` : '-';
    document.getElementById(`b-busy-${p.variant}`).textContent = `${busy}/${p.units.length}`;
    const { layer } = state.maps[p.variant];
    layer.clearLayers();
    for (const u of p.units) {
      L.circleMarker([u[0], u[1]], { radius: 5, weight: 2, color: cssVar('--surface'), fillOpacity: 1,
        fillColor: cssVar(u[2] ? '--unit-enroute' : '--unit-available') }).addTo(layer);
    }
    if (state.progress[p.variant].length % 2 === 0) drawLine();
  });
  es.addEventListener('benchmark.done', (e) => {
    const d = JSON.parse(e.data);
    drawLine();
    setStatus(`Done · stored as ${d.label}`);
    document.getElementById('b-run').disabled = false;
    const table = {};
    for (const m of d.results) table[m.variant] = rowsOf(m);
    renderResults(table, `${d.settings.incidents} incidents × ${d.replications} seeds (${d.settings.seed}…) · ${d.settings.hours} h each`);
  });
  es.addEventListener('benchmark.failed', (e) => { setStatus('Failed: ' + JSON.parse(e.data).message); document.getElementById('b-run').disabled = false; });
}

function rowsOf(m) {
  return { 'mean response (min)': m.meanResponseMin, 'p95 response (min)': m.p95ResponseMin, 'critical mean (min)': m.meanCriticalMin,
    'critical p95 (min)': m.p95CriticalMin, 'within target (%)': m.withinTargetPct, 'critical within target (%)': m.criticalWithinTargetPct,
    'unit utilization (%)': m.utilizationPct, 'delayed (>2x target)': m.delayed, unserved: m.unserved, preemptions: m.preemptions, served: m.served };
}

function setStatus(t) { document.getElementById('b-status').textContent = t; }

async function run() {
  const body = { incidents: +document.getElementById('b-n').value, hours: +document.getElementById('b-h').value,
    seed: +document.getElementById('b-seed').value, replications: +document.getElementById('b-reps').value };
  try {
    await post('/api/benchmarks/run', body);
    state.progress = { baseline: [], optimized: [] };
    drawLine();
    document.getElementById('b-run').disabled = true;
    setStatus('Running… the first seed of the baseline and the optimized strategy is shown live.');
  } catch (e) { toast('Benchmark', e.message, 'error'); }
}

function renderStored(latest) {
  const table = {};
  for (const [key, metrics] of Object.entries(latest.table)) table[key.split('|')[0]] = metrics;
  renderResults(table, `Stored run ${latest.label} · ${latest.incidents} incidents per seed`);
}

function renderResults(table, caption) {
  const vs = VARIANTS.filter(v => table[v]);
  const box = document.getElementById('b-results');
  const thead = el('tr', {}, el('th', {}, 'Metric'), ...vs.map(v => el('th', { class: 'num' }, el('span', { class: 'swatch', style: `--c:${color(v)}` }), NAMES[v])));
  const body = ROWS.map(([row, better, fmt]) => {
    const vals = vs.map(v => table[v][row]);
    const best = better === 'lower' ? Math.min(...vals) : better === 'higher' ? Math.max(...vals) : null;
    return el('tr', {}, el('td', {}, row), ...vals.map(x => el('td', { class: `num ${best != null && x === best ? 'better' : ''}` },
      fmt(x ?? 0), best != null && x === best ? ' ✓' : '')));
  });
  const charts = el('div', { class: 'grid2' });
  box.replaceChildren(el('div', { class: 'label', style: 'margin-bottom:var(--sp-3)' }, `Results · ${caption}`),
    el('div', { class: 'legend', style: 'margin-bottom:var(--sp-3)' }, ...vs.map(v => el('span', {}, el('i', { style: `--c:${color(v)}` }), NAMES[v]))),
    charts, el('details', { open: true, style: 'margin-top:var(--sp-4)' }, el('summary', { class: 'label' }, 'Table view'), el('table', {}, thead, ...body)));
  for (const [row, better, fmt] of ROWS.slice(0, 6).filter((r, k) => [0, 1, 2, 4].includes(k)).concat([ROWS[7]])) {
    const c = el('div', {});
    charts.append(c);
    barRows(c, vs.map(v => ({ name: NAMES[v].replace(' (baseline)', ''), color: color(v), value: table[v][row] ?? 0 })),
      { title: `${row}${better === 'lower' ? ' · lower is better' : ' · higher is better'}`, fmt, better });
  }
}
