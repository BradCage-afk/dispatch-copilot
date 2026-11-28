// Priority-sorted incident queue with FLIP reorder animation.
import { el, PRIO, TYPE_ICON, confChip, dur, reducedMotion } from './util.js';

export class Queue {
  constructor(root, { onSelect }) {
    this.root = root; this.onSelect = onSelect; this.cards = new Map(); this.selected = null;
  }

  render(incidents, now) {
    const sorted = [...incidents].sort((a, b) => b.priorityScore - a.priorityScore || a.createdAt - b.createdAt);
    const before = new Map();
    for (const [id, c] of this.cards) before.set(id, c.getBoundingClientRect().top);
    const live = new Set(sorted.map(i => i.id));
    for (const [id, c] of this.cards) if (!live.has(id)) { c.remove(); this.cards.delete(id); }
    if (!sorted.length) {
      this.root.replaceChildren(el('div', { class: 'empty' }, 'No open incidents. Type a report or run the demo.'));
      return;
    }
    this.root.querySelector('.empty')?.remove();
    sorted.forEach((i, idx) => {
      const card = this.card(i, now);
      const old = this.cards.get(i.id);
      if (old) old.replaceWith(card);
      this.cards.set(i.id, card);
      const at = this.root.children[idx];
      if (at !== card) this.root.insertBefore(card, at || null);
      if (old) card.style.animation = 'none';
    });
    if (reducedMotion()) return;
    for (const [id, c] of this.cards) {           // FLIP: animate from old position to new
      const was = before.get(id);
      if (was == null) continue;
      const dy = was - c.getBoundingClientRect().top;
      if (Math.abs(dy) < 2) continue;
      c.animate([{ transform: `translateY(${dy}px)` }, { transform: 'none' }], { duration: 300, easing: 'cubic-bezier(0.2,0.8,0.2,1)' });
    }
  }

  card(i, now) {
    const p = PRIO[i.priorityLabel];
    return el('div', {
      class: `card prio-${i.priorityLabel}`, role: 'option', tabindex: 0, 'aria-selected': String(this.selected === i.id),
      'data-id': i.id, onclick: () => this.onSelect(i.id), onkeydown: (e) => { if (e.key === 'Enter') this.onSelect(i.id); },
    },
      el('div', { class: 'row' },
        el('span', { class: 'prio' }, `${p.icon} ${p.label}`), el('span', { class: 'mono' }, Math.round(i.priorityScore)),
        el('span', {}, `${TYPE_ICON[i.type] || ''} ${i.type}`), el('span', { class: 'age mono' }, dur(now - i.createdAt))),
      el('div', { class: 'summary' }, i.summary),
      el('div', { class: 'row loc' }, `⌖ ${i.locationName}`, confChip(i.locConfidence)),
      el('div', { class: 'row' },
        el('span', { class: 'status' }, i.status.replaceAll('_', ' ')),
        i.units?.length ? el('span', { class: 'chip mono' }, i.units.join(' ')) : null,
        i.pending?.length ? el('span', { class: 'chip' }, `waiting: ${i.pending.length}`) : null,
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
