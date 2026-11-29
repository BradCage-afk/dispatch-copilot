// Incident detail: original message with evidence spans, extracted fields, factor breakdown, units, timeline.
import { api, post, patch } from './api.js';
import { el, PRIO, TYPE_ICON, confChip, clock, dur, prioBadge, toast } from './util.js';

const TYPES = ['FIRE', 'MEDICAL', 'ACCIDENT', 'CRIME', 'RESCUE', 'OTHER'];

export class Detail {
  constructor(root, { onChanged, onResolve, onClose }) {
    this.root = root; this.onChanged = onChanged; this.onResolve = onResolve; this.onClose = onClose; this.id = null;
  }

  async show(id) {
    this.id = id;
    if (id == null) { this.root.replaceChildren(el('div', { class: 'empty' }, 'Select an incident to see why it ranks where it does.')); return; }
    try {
      const d = await api(`/api/incidents/${id}`);
      if (this.id === id) this.render(d);
    } catch (e) { toast('Could not load incident', e.message, 'error'); }
  }

  refresh() { if (this.id != null) this.show(this.id); }

  render(d) {
    let ex = null;
    try { ex = JSON.parse(d.extractionJson || '{}'); } catch { ex = null; }
    const x = ex && ex.extraction;
    const spans = [];
    const fieldRows = [];
    const addField = (name, value, f) => {
      if (!f) return;
      const k = spans.length;
      if (f.start >= 0) spans.push({ start: f.start, end: f.end, k });
      const row = el('span', { class: 'k fill', 'data-span': k, onmouseenter: () => this.hot(k, true), onmouseleave: () => this.hot(k, false) }, name);
      fieldRows.push(row, el('span', { class: 'fill' }, value), el('span', { class: 'fill' }, confChip(f.confidence)));
      if (f.evidence) fieldRows.push(el('span', { class: 'ev' }, `“${f.evidence}”`));
    };
    if (x) {
      addField('Type', `${TYPE_ICON[x.type.value] || ''} ${x.type.value}`, x.type);
      addField('Severity', `${x.severity.value} / 5`, x.severity);
      addField('People', String(x.people.value), x.people);
      for (const h of x.hazards) addField('Hazard', h.value.toLowerCase(), h);
      for (const v of x.vulnerable) addField('Vulnerable', v.value.toLowerCase(), v);
      if (x.location.value) addField('Location', x.location.value, x.location);
    }
    const loc = ex && ex.location;
    if (loc) fieldRows.push(el('span', { class: 'k' }, 'Resolved'), el('span', {}, `${d.locationName} (±${d.uncertaintyM} m)`), confChip(d.locConfidence));

    const factors = (d.factors || []).slice().sort((a, b) => b.contribution - a.contribution);
    const maxC = Math.max(1, ...factors.map(f => f.contribution));
    const events = d.events || [];

    this.root.replaceChildren(el('div', { class: 'detail' },
      el('h2', {}, el('span', { class: 'mono' }, `#${d.id}`), prioBadge(d), el('span', { class: 'chip' }, d.status.replaceAll('_', ' ')),
        el('button', { class: 'btn small close-detail', title: 'Close (Esc)', 'aria-label': 'Close details', onclick: () => this.onClose && this.onClose() }, '✕'),
        d.surgeCluster ? el('span', { class: 'chip surge' }, `SURGE ${d.surgeCluster}`) : null),
      el('div', {}, d.summary),
      el('section', {}, el('span', { class: 'label' }, `Original message · ${d.language} · extractor: ${d.extractor}`),
        this.highlight(d.originalText || '', spans),
        d.reportCount > 1 ? el('div', { class: 'muted', style: 'margin-top:var(--sp-2)' }, `${d.reportCount} reports merged (deduplicated)`) : null),
      el('section', {}, el('span', { class: 'label' }, 'Extracted fields · confidence · evidence'), el('div', { class: 'fields' }, fieldRows)),
      el('section', {}, el('span', { class: 'label' }, `Priority ${d.priorityScore.toFixed(1)} = sum of factors`),
        el('div', { class: 'factors' }, factors.map(f => [
          el('div', { class: 'factor' }, el('span', {}, f.factor), el('span', { class: 'bar' }, el('i', { style: `width:${100 * f.contribution / maxC}%` })),
            el('span', { class: 'mono' }, f.contribution.toFixed(1))),
          el('div', { class: 'factor' }, el('span', {}), el('span', { class: 'why' }, `${f.explanation} · weight ${f.weight}`))]))),
      el('section', {}, el('span', { class: 'label' }, 'Units'),
        (d.assignments || []).length ? el('div', { class: 'fields' }, (d.assignments || []).map(a => [
          el('span', { class: 'mono' }, a.unitId), el('span', {}, `${a.status.toLowerCase()} · ETA ${dur(a.etaS * 1000)} · ${(a.distanceM / 1000).toFixed(1)} km via ${a.routeSource}`),
          el('span', { class: 'faint' }, a.strategy)])) : el('span', { class: 'muted' }, d.pending?.length ? `waiting for ${d.pending.join(', ')}` : 'none'),
        d.recommended ? el('div', { class: 'actions', style: 'margin-top:var(--sp-2)' },
          el('span', {}, `Recommended: ${d.recommended.map(p => p.unitId).join(', ')}`),
          el('button', { class: 'btn small primary', onclick: () => this.act(() => post(`/api/incidents/${d.id}/approve`)) }, 'Approve dispatch')) : null),
      d.status !== 'RESOLVED' ? el('section', {}, el('span', { class: 'label' }, 'Operator'),
        el('div', { class: 'actions' },
          el('button', { class: 'btn small', onclick: () => this.onResolve && this.onResolve(d.id) }, 'Resolve (r)'),
          this.select('Type', TYPES, d.type, v => this.act(() => patch(`/api/incidents/${d.id}`, { type: v }))),
          this.select('Severity', ['1', '2', '3', '4', '5'], String(d.severity), v => this.act(() => patch(`/api/incidents/${d.id}`, { severity: +v })))),
        el('div', { class: 'faint', style: 'margin-top:var(--sp-2)' }, 'Drag the pin on the map to correct the location. Corrections are logged and teach the geocoder.')) : null,
      el('section', {}, el('span', { class: 'label' }, 'Timeline'),
        el('ol', { class: 'timeline' }, events.map(e => el('li', {}, el('span', { class: 't' }, clock(e.at)), el('b', {}, e.kind.replaceAll('_', ' ')), ' ', e.detail)))),
    ));
  }

  highlight(text, spans) {
    const box = el('div', { class: 'original', lang: 'und' });
    const sorted = spans.filter(s => s.end > s.start).sort((a, b) => a.start - b.start);
    let at = 0;
    for (const s of sorted) {
      if (s.start < at) continue;
      box.append(text.slice(at, s.start), el('mark', { 'data-span': s.k }, text.slice(s.start, s.end)));
      at = s.end;
    }
    box.append(text.slice(at));
    return box;
  }

  hot(k, on) { this.root.querySelectorAll(`mark[data-span="${k}"]`).forEach(m => m.classList.toggle('hot', on)); }

  select(label, options, value, onChange) {
    const s = el('select', { 'aria-label': label, onchange: (e) => onChange(e.target.value) }, options.map(o => el('option', { value: o, selected: o === value }, `${label}: ${o}`)));
    return s;
  }

  async act(fn) {
    try { await fn(); this.onChanged && this.onChanged(); this.refresh(); }
    catch (e) { toast('Action failed', e.message, 'error'); }
  }
}
