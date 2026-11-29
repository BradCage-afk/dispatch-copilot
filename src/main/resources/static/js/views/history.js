// History: search past incidents (type, status, time range), page through them, export CSV, open one in Live.
import { api } from '../api.js';
import { el, PRIO, dur, toast } from '../util.js';

const PAGE = 25;
let st;

export async function mount(root) {
  st = { page: 0 };
  const type = el('select', { id: 'h-type', 'aria-label': 'Type' }, el('option', { value: '' }, 'All types'),
    ...['FIRE', 'MEDICAL', 'ACCIDENT', 'CRIME', 'RESCUE', 'OTHER'].map(t => el('option', { value: t }, t)));
  const status = el('select', { id: 'h-status', 'aria-label': 'Status' }, el('option', { value: '' }, 'Any status'),
    ...['NEW', 'ASSIGNED', 'UNITS_EN_ROUTE', 'ON_SCENE', 'RESOLVED'].map(t => el('option', { value: t }, t.replaceAll('_', ' '))));
  const range = el('select', { id: 'h-range', 'aria-label': 'Time range' },
    ...[['', 'Any time'], ['6', 'Last 6 hours'], ['24', 'Last 24 hours'], ['168', 'Last 7 days']].map(([v, l]) => el('option', { value: v }, l)));
  const source = el('select', { id: 'h-source', 'aria-label': 'Source' },
    el('option', { value: 'live' }, 'Live reports only'), el('option', { value: 'all' }, 'Include simulated history'));
  for (const s of [type, status, range, source]) s.addEventListener('change', () => { st.page = 0; load(); });
  root.replaceChildren(el('div', { class: 'page' },
    el('div', {}, el('h1', {}, 'History'), el('p', { class: 'muted', style: 'margin:var(--sp-1) 0 0' },
      'Every incident stored in the database, newest first. Click a row to open it on the Live tab. Times are simulated time (IST).')),
    el('div', { class: 'box' },
      el('div', { class: 'history-filters' }, type, status, range, source, el('span', { class: 'spacer' }),
        el('button', { class: 'btn', onclick: exportCsv }, 'Export CSV')),
      el('div', { id: 'h-table', style: 'margin-top:var(--sp-3)' }),
      el('div', { class: 'pager', style: 'margin-top:var(--sp-3)' },
        el('span', { class: 'muted', id: 'h-info' }),
        el('button', { class: 'btn small', id: 'h-prev', onclick: () => { st.page--; load(); } }, '‹ Newer'),
        el('button', { class: 'btn small', id: 'h-next', onclick: () => { st.page++; load(); } }, 'Older ›')))));
  await load();
}

export function shown() { load(); }

async function query() {
  const p = new URLSearchParams();
  const v = (id) => document.getElementById(id).value;
  if (v('h-type')) p.set('type', v('h-type'));
  if (v('h-status')) p.set('status', v('h-status'));
  if (v('h-source') === 'live') p.set('liveOnly', 'true');
  if (v('h-range')) {
    const now = (await api('/api/sim/state')).now;
    p.set('from', String(now - +v('h-range') * 3_600_000));
  }
  return p;
}

async function load() {
  const p = await query();
  p.set('page', String(st.page));
  p.set('size', String(PAGE));
  try {
    const r = await api(`/api/history?${p}`);
    render(r.items);
    const pages = Math.max(1, Math.ceil(r.total / PAGE));
    document.getElementById('h-info').textContent = `${r.total} incidents · page ${st.page + 1} of ${pages}`;
    document.getElementById('h-prev').disabled = st.page === 0;
    document.getElementById('h-next').disabled = st.page + 1 >= pages;
  } catch (e) { toast('History', e.message, 'error'); }
}

function render(items) {
  const box = document.getElementById('h-table');
  if (!items.length) { box.replaceChildren(el('div', { class: 'empty' }, 'No incidents match these filters.')); return; }
  const fmt = (ms) => new Date(ms).toLocaleString('en-GB', { timeZone: 'Asia/Kolkata', day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit', hour12: false });
  box.replaceChildren(el('table', { class: 'history-table' },
    el('thead', {}, el('tr', {}, ...['#', 'Called', 'Type', 'Priority', 'Status', 'Location', 'Response', 'Source'].map(h => el('th', {}, h)))),
    el('tbody', {}, items.map(i => el('tr', { tabindex: 0, title: i.summary,
      onclick: () => open(i.id), onkeydown: (e) => { if (e.key === 'Enter') open(i.id); } },
      el('td', { class: 'mono' }, i.id), el('td', { class: 'mono' }, fmt(i.createdAt)), el('td', {}, i.type),
      el('td', {}, el('span', { class: `prio prio-${i.priorityLabel}` }, `${PRIO[i.priorityLabel].icon} ${Math.round(i.priorityScore)}`)),
      el('td', {}, i.status.replaceAll('_', ' ')), el('td', {}, i.locationName),
      el('td', { class: 'num' }, i.firstArrivalAt ? dur(i.firstArrivalAt - i.createdAt) : '–'),
      el('td', { class: 'muted' }, i.extractor))))));
}

function open(id) { document.dispatchEvent(new CustomEvent('open-incident', { detail: id })); }

async function exportCsv() {
  const p = await query();
  window.location.href = `/api/history.csv?${p}`;
}
