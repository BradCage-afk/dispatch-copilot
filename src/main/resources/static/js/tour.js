// Guided demo: a step-by-step tour that drives the app itself, for presentations and vivas.
// Each step can run an action (send a call, select an incident, start a scenario, switch tabs) and highlights
// the part of the screen to look at. Back, Next and Exit at all times; Esc exits.
import { post } from './api.js';
import { el, toast } from './util.js';

const sleep = (ms) => new Promise(r => setTimeout(r, ms));

/** Waits until fn() is truthy (polling), up to ms. */
async function until(fn, ms = 15000) {
  const t0 = Date.now();
  while (Date.now() - t0 < ms) { const v = fn(); if (v) return v; await sleep(250); }
  return null;
}

export class Tour {
  /** hooks: {showView(name), select(id), state() -> {incidents: Map}, quickOpen(preset), deselect()} */
  constructor(hooks) { this.h = hooks; this.k = 0; this.card = null; }

  steps() {
    const h = this.h;
    const box = () => document.getElementById('msg');
    return [
      { title: 'Welcome', target: null,
        text: 'This tour runs the system for you in about three minutes. It starts by resetting the simulation, so the map is empty. '
          + 'Everything here is simulated; nothing is sent to a real emergency service.',
        enter: async () => { h.showView('live'); await post('/api/sim/reset'); await post('/api/sim/speed', { speed: 20 }); h.deselect(); } },
      { title: '1 · A caller speaks code-mixed Hinglish', target: '#input-panel',
        text: 'A dispatcher types (or the mic transcribes) what the caller said: "bhai silk board ke paas aag lagi hai, building mein log phase hai". '
          + 'Even before sending, the system has understood it: the live card shows the type, the place and a priority.',
        enter: async () => {
          const b = box();
          b.value = 'bhai silk board ke paas aag lagi hai, building mein log phase hai, bahut dhuan hai';
          b.dispatchEvent(new Event('input'));
          await until(() => !document.getElementById('preview').classList.contains('hidden'), 5000);
        } },
      { title: '2 · Send it: an incident is created and units are dispatched', target: '#queue-panel',
        text: 'The call becomes a ranked incident in the queue. The Hungarian algorithm picks the best fire engine and ambulance, '
          + 'and they start driving along real roads. The card counts down to the first arrival.',
        enter: async () => {
          document.getElementById('send').click();
          const inc = await until(() => [...h.state().incidents.values()][0]);
          if (inc) h.select(inc.id);
        } },
      { title: '3 · Every decision is explained', target: '#detail',
        text: 'The highlighted words show exactly what the model understood ("aag" = fire, "phase" = trapped). '
          + 'The bars show how the priority score was built. If the pin were wrong, the dispatcher could drag it; corrections teach the system.',
        enter: async () => {} },
      { title: '4 · Lodging a report without typing', target: '#fab-report',
        text: 'Dispatchers can also use Report emergency (or press N, or right-click the map): tap the type, pick the place, set severity and dispatch. '
          + 'The form warns if the same event is already open nearby.',
        enter: async () => {} },
      { title: '5 · A surge: monsoon flooding in Bellandur', target: '#map',
        text: 'Seven flood calls arrive within twenty seconds. DBSCAN clustering spots the surge, raises those priorities, '
          + 'outlines the area on the map and calls in mutual-aid units from outside the city.',
        enter: async () => {
          h.deselect();
          await post('/api/scenarios/monsoon/run');
          await post('/api/sim/speed', { speed: 30 });
          await until(() => !document.getElementById('surge').classList.contains('hidden'), 25000);
        } },
      { title: '6 · Does it actually help? The benchmark', target: '#view-benchmark',
        text: 'The same seeded set of calls is replayed with a naive "nearest free unit" dispatcher and with the optimised one. '
          + 'The table below the maps compares response times, calls reached within target and badly delayed calls.',
        enter: async () => {
          h.showView('benchmark');
          await sleep(800);
          document.getElementById('b-results')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
        } },
      { title: '7 · How good is the language model?', target: '#view-models',
        text: 'Rule-based extraction versus the trained model on 500 held-out calls with wording never seen in training, across 7 language variants. '
          + 'Honest numbers, including where each approach is weaker.',
        enter: async () => { h.showView('models'); } },
      { title: 'That is the tour', target: null,
        text: 'Back on the live map, the flood incidents are being worked. The About tab summarises the project; '
          + 'the guide (?) lists every feature and shortcut. Thank you!',
        enter: async () => { h.showView('live'); } },
    ];
  }

  async start() {
    this.list = this.steps();
    this.k = 0;
    document.addEventListener('keydown', this.onKey = (e) => { if (e.key === 'Escape') { e.stopPropagation(); this.stop(); } }, true);
    await this.go(0);
  }

  async go(k) {
    this.k = Math.max(0, Math.min(this.list.length - 1, k));
    const s = this.list[this.k];
    this.render(s, true);
    try { await s.enter(); } catch (e) { toast('Tour step failed', e.message, 'warn'); }
    if (this.card) this.render(s, false);
  }

  render(s, busy) {
    document.querySelectorAll('.tour-focus').forEach(e => e.classList.remove('tour-focus'));
    if (s.target) document.querySelector(s.target)?.classList.add('tour-focus');
    const last = this.k === this.list.length - 1;
    const card = el('div', { class: 'tour', role: 'dialog', 'aria-label': 'Guided demo', 'aria-live': 'polite' },
      el('div', { class: 'label' }, `Guided demo · step ${this.k + 1} of ${this.list.length}`),
      el('h3', {}, s.title),
      el('div', {}, s.text),
      el('div', { class: 'tour-nav' },
        el('button', { class: 'btn small', onclick: () => this.stop() }, 'Exit'),
        el('span', { class: 'spacer' }),
        busy ? el('span', { class: 'muted' }, 'Working…') : null,
        el('button', { class: 'btn small', disabled: this.k === 0 || busy, onclick: () => this.go(this.k - 1) }, 'Back'),
        el('button', { class: 'btn small primary', disabled: busy, onclick: () => last ? this.stop() : this.go(this.k + 1) }, last ? 'Finish' : 'Next')));
    if (this.card) this.card.replaceWith(card); else document.body.append(card);
    this.card = card;
    if (!busy) card.querySelector('.btn.primary')?.focus();
  }

  stop() {
    this.card?.remove();
    this.card = null;
    document.querySelectorAll('.tour-focus').forEach(e => e.classList.remove('tour-focus'));
    if (this.onKey) document.removeEventListener('keydown', this.onKey, true);
  }
}

