// Quick report: lodge an emergency in a few taps. Type -> where (map click, place search or device location) ->
// severity, people, hazards -> Dispatch. No free text needed; every field is certain, so nothing is extracted.
import { api, post } from './api.js';
import { el, toast } from './util.js';
import { prefs } from './prefs.js';

const ICONS = {   // simple line icons (stroke = currentColor)
  ACCIDENT: '<path d="M3 15h18l-2-5-3-1H8l-3 1-2 5z"/><circle cx="7" cy="16.5" r="1.8"/><circle cx="17" cy="16.5" r="1.8"/><path d="M14 3l1 3M18 4l-2 2.5M10 4l2 2.5"/>',
  FIRE: '<path d="M12 22c4 0 7-3 7-7 0-4-3-6-4-10-2 2-2 4-2 6-1-1-2-3-2-5-3 3-6 6-6 9 0 4 3 7 7 7z"/>',
  MEDICAL: '<rect x="3" y="3" width="18" height="18" rx="4"/><path d="M12 7v10M7 12h10"/>',
  CRIME: '<path d="M12 2l8 3v6c0 5-3.5 9-8 11-4.5-2-8-6-8-11V5z"/><path d="M12 8v5M12 16v.5"/>',
  RESCUE: '<path d="M2 18c2-1.5 4-1.5 6 0s4 1.5 6 0 4-1.5 6 0"/><path d="M2 14c2-1.5 4-1.5 6 0s4 1.5 6 0 4-1.5 6 0"/><circle cx="12" cy="6" r="3"/>',
  OTHER: '<circle cx="12" cy="12" r="9"/><path d="M12 8v5M12 16v.5"/>',
};
const TYPES = ['ACCIDENT', 'FIRE', 'MEDICAL', 'CRIME', 'RESCUE', 'OTHER'];
const SEVERITY = [[1, 'Minor', '--prio-low'], [2, 'Moderate', '--prio-medium'], [3, 'Serious', '--prio-high'],
  [4, 'Major', '--prio-critical'], [5, 'Life-threatening', '--prio-critical']];
const HAZARDS = [['BLEEDING', 'Bleeding'], ['TRAPPED', 'Trapped'], ['UNCONSCIOUS', 'Unconscious'], ['FIRE', 'Fire'],
  ['SMOKE', 'Smoke'], ['FLOODING', 'Flooding'], ['WEAPON', 'Weapon']];
const VULNERABLE = [['CHILD', 'Child'], ['ELDERLY', 'Elderly'], ['PREGNANT', 'Pregnant']];
/** Sensible starting points per type, so the common case is two taps: type, place, dispatch. */
const DEFAULTS = {
  ACCIDENT: { severity: 3, hazards: [] }, FIRE: { severity: 3, hazards: ['FIRE', 'SMOKE'] }, MEDICAL: { severity: 3, hazards: [] },
  CRIME: { severity: 2, hazards: [] }, RESCUE: { severity: 3, hazards: ['TRAPPED'] }, OTHER: { severity: 2, hazards: [] },
};

export class QuickReport {
  constructor(map, { onCreated, openIncidents, onOpenExisting }) {
    this.map = map;
    this.onCreated = onCreated;
    this.openIncidents = openIncidents || (() => []);
    this.onOpenExisting = onOpenExisting;
    this.places = null;
    this.reset();
  }

  reset(type = prefs.get('quickType') || 'ACCIDENT') {
    this.s = { type, severity: DEFAULTS[type].severity, people: 1, hazards: new Set(DEFAULTS[type].hazards),
      vulnerable: new Set(), lat: null, lon: null, place: null, label: null, note: '' };
  }

  async open(preset = {}) {
    if (!this.places) this.places = await api('/api/places').catch(() => []);
    if (!this.modal) this.reset();
    if (preset.lat != null) this.setPoint(preset.lat, preset.lon);
    this.render();
  }

  close(keep = false) {
    this.modal?.remove();
    this.modal = null;
    if (!keep) { this.map.setTarget(null); this.reset(); }
  }

  setPoint(lat, lon) {
    this.s.lat = lat; this.s.lon = lon; this.s.place = null;
    const near = this.nearest(lat, lon);
    this.s.label = near && near.d < 600 ? `near ${near.p.name} (${Math.round(near.d)} m)` : `${lat.toFixed(5)}, ${lon.toFixed(5)}`;
    this.map.setTarget([lat, lon]);
  }

  setPlace(p) {
    this.s.place = p.id; this.s.lat = null; this.s.lon = null; this.s.label = p.name;
    this.map.setTarget([p.lat, p.lon]);
    this.map.map.flyTo([p.lat, p.lon], Math.max(this.map.map.getZoom(), 14), { duration: 0.6 });
  }

  nearest(lat, lon) {
    let best = null;
    const here = L.latLng(lat, lon);
    for (const p of this.places || []) {
      const d = here.distanceTo([p.lat, p.lon]);
      if (!best || d < best.d) best = { p, d };
    }
    return best;
  }

  render() {
    const s = this.s;
    const toggle = (set, key) => { set.has(key) ? set.delete(key) : set.add(key); this.render(); };
    const chip = (label, pressed, onclick, cvar) => el('button', { class: 'qr-chip', 'aria-pressed': String(pressed), onclick, style: cvar ? `--c:var(${cvar})` : null }, label);
    const results = el('div', { class: 'qr-results hidden', role: 'listbox' });
    const search = el('input', { type: 'search', placeholder: 'Search a place: Silk Board, मैजेस्टिक, ಕೋರಮಂಗಲ…', 'aria-label': 'Search place',
      oninput: (e) => this.suggest(e.target.value, results),
      onkeydown: (e) => { if (e.key === 'ArrowDown') results.querySelector('button')?.focus(); } });

    const body = el('div', { class: 'qr', role: 'dialog', 'aria-label': 'Report an emergency' },
      el('div', { style: 'display:flex;align-items:center;gap:var(--sp-3)' }, el('h2', {}, 'Report emergency'),
        el('span', { class: 'spacer' }), el('span', { class: 'kbd-hint' }, 'N to open · Esc to close · Ctrl+Enter to dispatch')),
      el('div', { class: 'qr-row' }, el('span', { class: 'label' }, '1 · What happened'),
        el('div', { class: 'qr-types' }, TYPES.map(t => el('button', {
          class: 'qr-type', 'aria-pressed': String(s.type === t),
          onclick: () => { const keep = { lat: s.lat, lon: s.lon, place: s.place, label: s.label, people: s.people, note: s.note }; prefs.set('quickType', t); this.reset(t); Object.assign(this.s, keep); this.render(); },
        }, svg(ICONS[t]), t)))),
      el('div', { class: 'qr-row' }, el('span', { class: 'label' }, '2 · Where'),
        el('div', { class: 'qr-where' }, search,
          el('button', { class: 'btn', onclick: () => { this.close(true); this.map.pick((ll) => { this.setPoint(ll.lat, ll.lng); this.open(); }); } }, 'Pick on map'),
          el('button', { class: 'btn', onclick: () => this.locate() }, 'My location'), results),
        el('span', { class: `qr-loc ${s.label ? '' : 'missing'}` }, s.label ? `✓ ${s.label}` : 'No location yet: search, pick on the map, or right-click the map')),
      el('div', { class: 'qr-row' }, el('span', { class: 'label' }, '3 · How bad'),
        el('div', { class: 'qr-chips' }, SEVERITY.map(([v, l, c]) => chip(`${v} · ${l}`, s.severity === v, () => { s.severity = v; this.render(); }, c)))),
      el('div', { style: 'display:grid;grid-template-columns:auto 1fr;gap:var(--sp-5);align-items:start' },
        el('div', { class: 'qr-row' }, el('span', { class: 'label' }, 'People hurt or at risk'),
          el('div', { class: 'qr-stepper' },
            el('button', { class: 'btn small', 'aria-label': 'fewer', onclick: () => { s.people = Math.max(1, s.people - 1); this.render(); } }, '−'),
            el('output', {}, String(s.people)),
            el('button', { class: 'btn small', 'aria-label': 'more', onclick: () => { s.people = Math.min(99, s.people + 1); this.render(); } }, '+'))),
        el('div', { class: 'qr-row' }, el('span', { class: 'label' }, 'Hazards · vulnerable people'),
          el('div', { class: 'qr-chips' }, HAZARDS.map(([k, l]) => chip(l, s.hazards.has(k), () => toggle(s.hazards, k), '--accent')),
            VULNERABLE.map(([k, l]) => chip(l, s.vulnerable.has(k), () => toggle(s.vulnerable, k), '--accent'))))),
      el('div', { class: 'qr-row' }, el('span', { class: 'label' }, 'Note (optional)'),
        el('input', { type: 'text', value: s.note, maxlength: 500, placeholder: 'e.g. white car, driver stuck, near the bus stop', oninput: (e) => { s.note = e.target.value; } })),
      this.duplicateWarning(),
      el('div', { class: 'qr-summary' }, summary(s)),
      el('div', { class: 'qr-actions' },
        el('button', { class: 'btn', onclick: () => this.close() }, 'Cancel'),
        el('button', { class: 'btn primary', id: 'qr-send', disabled: !s.label, onclick: () => this.submit() }, '▶ Dispatch')));

    const modal = el('div', { class: 'modal', onclick: (e) => { if (e.target === modal) this.close(); },
      onkeydown: (e) => {
        if (e.key === 'Escape') { e.stopPropagation(); this.close(); }
        if (e.key === 'Enter' && (e.ctrlKey || e.metaKey) && s.label) this.submit();
      } }, body);
    const hadFocusOnSearch = this.modal && document.activeElement?.type === 'search';
    if (this.modal) { modal.style.animation = 'none'; body.style.animation = 'none'; }   // re-render without replaying the entrance
    this.modal?.replaceWith(modal);
    if (!this.modal) document.body.append(modal);
    this.modal = modal;
    if (!s.label || hadFocusOnSearch) search.focus();
  }

  /** Where the report will land on the map. */
  point() {
    const s = this.s;
    if (s.lat != null) return [s.lat, s.lon];
    const p = (this.places || []).find(x => x.id === s.place);
    return p ? [p.lat, p.lon] : null;
  }

  /** The server merges reports about the same event; say so before submitting, and offer to open that incident. */
  duplicateWarning() {
    const at = this.point();
    if (!at) return null;
    const here = L.latLng(at);
    const compatible = (a, b) => a === b || a === 'OTHER' || b === 'OTHER'
      || [['ACCIDENT', 'MEDICAL'], ['RESCUE', 'FIRE'], ['RESCUE', 'MEDICAL']].some(([x, y]) => (a === x && b === y) || (a === y && b === x));
    const near = this.openIncidents()
      .map(i => ({ i, d: here.distanceTo([i.lat, i.lon]) }))
      .filter(x => x.d <= 300 && compatible(x.i.type, this.s.type))
      .sort((a, b) => a.d - b.d)[0];
    if (!near) return null;
    return el('div', { class: 'qr-dup', role: 'alert' },
      el('span', {}, `#${near.i.id} ${near.i.type.toLowerCase()} is already open ${Math.round(near.d)} m away. `
        + 'Dispatching will add this report to it rather than create a new incident.'),
      el('button', { class: 'btn small', onclick: () => { this.close(); this.onOpenExisting && this.onOpenExisting(near.i.id); } }, `Open #${near.i.id} instead`));
  }

  suggest(q, box) {
    const t = q.trim().toLowerCase();
    if (t.length < 2) { box.classList.add('hidden'); return; }
    const hits = (this.places || []).filter(p => p.name.toLowerCase().includes(t) || (p.aliases || []).some(a => a.toLowerCase().includes(t)))
      .sort((a, b) => (a.name.toLowerCase().startsWith(t) ? 0 : 1) - (b.name.toLowerCase().startsWith(t) ? 0 : 1)).slice(0, 8);
    box.replaceChildren(...hits.map(p => el('button', { role: 'option', onclick: () => { this.setPlace(p); this.render(); },
      onkeydown: (e) => { if (e.key === 'ArrowDown') e.target.nextElementSibling?.focus(); if (e.key === 'ArrowUp') e.target.previousElementSibling?.focus(); } },
      p.name, el('span', { class: 'faint' }, ` · ${p.kind.replace('_', ' ')}`))));
    box.classList.toggle('hidden', hits.length === 0);
  }

  locate() {
    if (!navigator.geolocation) { toast('Location', 'This browser cannot share its location', 'warn'); return; }
    navigator.geolocation.getCurrentPosition((pos) => {
      const { latitude: lat, longitude: lon } = pos.coords;
      if (lat < 12.8 || lat > 13.2 || lon < 77.4 || lon > 77.85) { toast('Location', 'You appear to be outside Bengaluru; pick on the map instead', 'warn'); return; }
      this.setPoint(lat, lon);
      this.map.map.flyTo([lat, lon], 15, { duration: 0.6 });
      this.render();
    }, () => toast('Location', 'Location permission denied', 'warn'), { timeout: 8000 });
  }

  async submit() {
    const s = this.s;
    if (!s.label || this.sending) return;
    this.sending = true;
    try {
      const r = await post('/api/incidents/quick', {
        type: s.type, severity: s.severity, people: s.people, hazards: [...s.hazards], vulnerable: [...s.vulnerable],
        lat: s.lat, lon: s.lon, placeId: s.place, note: s.note || null,
        messageId: `quick-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`,
      });
      this.close();
      toast(r.duplicate ? 'Linked to an existing incident' : 'Emergency lodged', `#${r.incident.id} · ${r.incident.priorityLabel} ${Math.round(r.incident.priorityScore)} · ${r.incident.locationName}`);
      this.onCreated && this.onCreated(r.incident);
    } catch (e) {
      toast('Could not lodge the report', e.message, 'error');
    } finally {
      this.sending = false;
    }
  }
}

function summary(s) {
  const sev = SEVERITY.find(x => x[0] === s.severity)[1].toLowerCase();
  const hz = [...s.hazards].map(h => h.toLowerCase()).join(', ');
  return `${sev} ${s.type.toLowerCase()} ${s.label ? s.label.startsWith('near') ? s.label : 'at ' + s.label : '(location needed)'} · ` +
    `${s.people} ${s.people === 1 ? 'person' : 'people'}${hz ? ' · ' + hz : ''}${s.vulnerable.size ? ' · incl. ' + [...s.vulnerable].map(v => v.toLowerCase()).join(', ') : ''}`;
}

function svg(paths) {
  const e = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  e.setAttribute('viewBox', '0 0 24 24');
  e.setAttribute('aria-hidden', 'true');
  e.innerHTML = paths;
  return e;
}
