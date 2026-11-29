// Priority-sorted incident queue with filters, live ETA countdowns, FLIP reorder animation,
// pending-resolve state (undoable) and a short "recently resolved" list.
import { el, PRIO, TYPE_ICON, confChip, dur, reducedMotion } from './util.js';

export class Queue {
  /**
   * @param root      element that holds the cards
   * @param opts      {onSelect(id), etaFor(incident) -> {ms, unit} | null, isResolving(id) -> bool, filters() -> {...}}
   */
  constructor(root, opts) {
    this.root = root;
    this.o = opts;
    this.cards = new Map();
    this.selected = null;
  }

  /** Incidents after the active filters. */
  visible(incidents) {
    const f = this.o.filters();
    return incidents.filter(i => (!f.critical || i.priorityLabel === 'CRITICAL')
      && (!f.unassigned || !(i.units && i.units.length))
      && (!f.type || i.type === f.type));
  }

  render(incidents, now) {
    const shown = this.visible(incidents);
    const sorted = [...shown].sort((a, b) => b.priorityScore - a.priorityScore || a.createdAt - b.createdAt);
    const before = new Map();
    for (const [id, c] of this.cards) before.set(id, c.getBoundingClientRect().top);
    const live = new Set(sorted.map(i => i.id));
    for (const [id, c] of this.cards) if (!live.has(id)) { c.remove(); this.cards.delete(id); }
    this.root.querySelector('.empty')?.remove();
    if (!sorted.length) {
      this.root.append(el('div', { class: 'empty' }, incidents.length
        ? 'No incidents match the filters.'
        : 'No open incidents. Press Report emergency, type a call, or run a demo scenario.'));
      return shown.length;
    }
    sorted.forEach((i, idx) => {
      const card = this.card(i, now);
      const old = this.cards.get(i.id);
      if (old) { old.replaceWith(card); card.style.animation = 'none'; }
      this.cards.set(i.id, card);
      const at = this.root.children[idx];
      if (at !== card) this.root.insertBefore(card, at || null);
    });
    if (!reducedMotion()) {
      for (const [id, c] of this.cards) {           // FLIP: animate from old position to new
        const was = before.get(id);
        if (was == null) continue;
        const dy = was - c.getBoundingClientRect().top;
        if (Math.abs(dy) < 2) continue;
        c.animate([{ transform: `translateY(${dy}px)` }, { transform: 'none' }], { duration: 300, easing: 'cubic-bezier(0.2,0.8,0.2,1)' });
      }
    }
    return shown.length;
  }

  card(i, now) {
    const p = PRIO[i.priorityLabel];
    const resolving = this.o.isResolving(i.id);
    const eta = this.o.etaFor(i);
    const etaText = i.status === 'ON_SCENE' ? 'on scene'
      : eta ? `${eta.unit} in ${dur(Math.max(0, eta.ms))}` : (i.pending?.length ? `waiting for ${i.pending.length} unit${i.pending.length > 1 ? 's' : ''}` : '');
    return el('div', {
      class: `card prio-${i.priorityLabel} ${resolving ? 'resolving' : ''}`, role: 'option', tabindex: 0,
      'aria-selected': String(this.selected === i.id), 'data-id': i.id,
      onclick: () => this.o.onSelect(i.id), onkeydown: (e) => { if (e.key === 'Enter') this.o.onSelect(i.id); },
    },
      el('div', { class: 'row' },
        el('span', { class: 'prio' }, `${p.icon} ${p.label}`), el('span', { class: 'mono' }, Math.round(i.priorityScore)),
        el('span', {}, `${TYPE_ICON[i.type] || ''} ${i.type}`), el('span', { class: 'age mono', title: 'time since the call' }, dur(now - i.createdAt))),
      el('div', { class: 'summary' }, i.summary),
      el("div", { class: "row loc" }, i.locationName, confChip(i.locConfidence)),
      el('div', { class: 'row' },
        el('span', { class: 'status' }, resolving ? 'resolving…' : i.status.replaceAll('_', ' ')),
        etaText ? el('span', { class: 'eta mono' }, etaText) : null,
        i.units?.length ? el('span', { class: 'chip mono' }, i.units.join(' ')) : null,
        i.reportCount > 1 ? el('span', { class: 'chip' }, `+${i.reportCount - 1} reports`) : null,
        i.surgeCluster ? el('span', { class: 'chip surge' }, 'SURGE') : null,
        i.requeued ? el('span', { class: 'chip requeued' }, 'RE-QUEUED') : null,
        i.recommended ? el('span', { class: 'chip' }, 'awaiting approval') : null));
  }

  select(id) {
    this.selected = id;
    for (const [cid, c] of this.cards) c.setAttribute('aria-selected', String(cid === id));
    this.cards.get(id)?.scrollIntoView({ block: 'nearest' });
  }

  ids() { return [...this.root.querySelectorAll('.card')].map(c => +c.dataset.id); }
}
