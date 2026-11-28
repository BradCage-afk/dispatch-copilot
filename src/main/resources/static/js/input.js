// Input panel: typed or spoken reports, waveform, streaming (partial) extraction preview, samples, scenarios.
import { api, post } from './api.js';
import { el, confChip, PRIO, TYPE_ICON, toast } from './util.js';

export const SAMPLES = [
  ['EN', 'Fire in a 3 storey building near Silk Board junction, people trapped on the top floor'],
  ['EN', 'Old man collapsed near MG Road metro, not breathing'],
  ['Hinglish', 'bhai accident ho gaya opp Phoenix mall, 2 log injured hai, ambulance bhejo'],
  ['हिन्दी', 'कोरमंगला में आग लगी है, लोग फंसे हुए हैं'],
  ['ಕನ್ನಡ', 'ಸಿಲ್ಕ್ ಬೋರ್ಡ್ ಹತ್ತಿರ ಅಪಘಾತ ಆಗಿದೆ, ಇಬ್ಬರು ಗಾಯಾಳು'],
  ['Kanglish', 'Majestic hattira jagala aagtide, obbana kaili chaaku ide'],
  ['EN', 'Flood water entering houses in Bellandur, many people stuck'],
  ['Hinglish', 'Hebbal flyover pe truck palat gaya, driver ghayal hai, khoon beh raha hai'],
];

export class InputPanel {
  constructor({ onPreview, onCommitted }) {
    this.onPreview = onPreview; this.onCommitted = onCommitted;
    this.box = document.getElementById('msg');
    this.interim = document.getElementById('interim');
    this.preview = document.getElementById('preview');
    this.wave = document.getElementById('wave');
    this.mic = document.getElementById('mic');
    this.lang = document.getElementById('lang');
    this.session = null;
    this.partialTimer = null;
    this.lastPartial = '';
    this.shown = new Set();

    document.getElementById('send').addEventListener('click', () => this.send());
    this.box.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); this.send(); } });
    this.box.addEventListener('input', () => this.partial(this.box.value));
    this.mic.addEventListener('click', () => this.toggleMic());

    const chips = document.getElementById('samples');
    chips.append(el('span', { class: 'label', style: 'align-self:center;margin-right:var(--sp-2)' }, 'Samples'));
    for (const [tag, text] of SAMPLES) {
      chips.append(el('button', { class: 'sample', title: text, onclick: () => { this.box.value = text; this.partial(text); this.box.focus(); } }, `${tag} · ${text}`));
    }
    this.drawIdle();
  }

  newSession() { this.session = `s-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`; this.shown.clear(); }

  /** Debounced progressive extraction. Never creates an incident. */
  partial(text) {
    clearTimeout(this.partialTimer);
    const t = text.trim();
    if (t.length < 6) { this.hidePreview(); return; }
    if (!this.session) this.newSession();
    this.partialTimer = setTimeout(async () => {
      if (t === this.lastPartial) return;
      this.lastPartial = t;
      try {
        const p = await post('/api/messages/partial', { text: t, sessionId: this.session });
        this.renderPreview(p);
        this.onPreview && this.onPreview(p);
      } catch { /* previews are best-effort */ }
    }, 350);
  }

  renderPreview(p) {
    const x = p.extraction, pr = p.priority;
    const rows = [];
    const row = (key, label, value, conf) => {
      const isNew = !this.shown.has(key + value);
      this.shown.add(key + value);
      rows.push(el('span', { class: `k ${isNew ? 'fill' : ''}`, style: `animation-delay:${rows.length * 20}ms` }, label),
        el('span', { class: isNew ? 'fill' : '' }, value), el('span', {}, conf == null ? '' : confChip(conf)));
    };
    row('t', 'Type', `${TYPE_ICON[x.type.value] || ''} ${x.type.value}`, x.type.confidence);
    if (p.location) row('l', 'Location', p.location.name, p.location.confidence);
    row('s', 'Severity', `${x.severity.value}/5`, x.severity.confidence);
    if (x.hazards.length) row('h', 'Hazards', x.hazards.map(h => h.value.toLowerCase()).join(', '), null);
    row('p', 'Priority', `${PRIO[pr.label].icon} ${pr.label} ${Math.round(pr.score)}`, null);
    this.preview.replaceChildren(el('div', { class: 'label', style: 'margin-bottom:var(--sp-2)' }, `Live extraction · ${x.language.primary}-${x.language.script} · not yet submitted`),
      el('div', { class: 'fields' }, rows));
    this.preview.classList.remove('hidden');
  }

  hidePreview() { this.preview.classList.add('hidden'); this.onPreview && this.onPreview(null); this.lastPartial = ''; }

  /** Commits the final text. The session id makes the call idempotent, so retries never duplicate incidents. */
  async send(text = this.box.value) {
    const t = text.trim();
    if (!t) return;
    if (!this.session) this.newSession();
    const messageId = this.session;
    this.session = null;
    clearTimeout(this.partialTimer);
    try {
      const r = await post('/api/messages', { text: t, messageId });
      this.box.value = '';
      this.interim.textContent = '';
      this.hidePreview();
      this.onCommitted && this.onCommitted(r);
      if (r.duplicate) toast('Linked to existing incident', `#${r.incident.id} now has ${r.incident.reportCount} reports`);
    } catch (e) {
      toast('Report rejected', e.message, 'error');
    }
  }

  // ---------------------------------------------------------------- speech
  async toggleMic() {
    if (this.rec) { this.rec.stop(); return; }
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SR) { toast('Speech recognition unavailable', 'This browser has no Web Speech API. Type the report instead.', 'warn'); return; }
    const rec = new SR();
    rec.lang = this.lang.value;
    rec.interimResults = true;
    rec.continuous = true;
    let finalText = '';
    this.newSession();
    rec.onresult = (e) => {
      let interim = '';
      for (let k = e.resultIndex; k < e.results.length; k++) {
        const r = e.results[k];
        if (r.isFinal) finalText += r[0].transcript + ' ';
        else interim += r[0].transcript;
      }
      this.box.value = (finalText + interim).trim();
      this.interim.textContent = interim ? `… ${interim}` : '';
      this.partial(this.box.value);
    };
    rec.onerror = (e) => toast('Microphone', e.error, 'warn');
    rec.onend = () => {
      this.rec = null;
      this.mic.classList.remove('rec');
      this.mic.setAttribute('aria-pressed', 'false');
      this.stopWave();
      if (this.box.value.trim()) this.send();
    };
    this.rec = rec;
    rec.start();
    this.mic.classList.add('rec');
    this.mic.setAttribute('aria-pressed', 'true');
    this.startWave();
  }

  async startWave() {
    try {
      this.stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const ctx = new AudioContext();
      const an = ctx.createAnalyser();
      an.fftSize = 256;
      ctx.createMediaStreamSource(this.stream).connect(an);
      this.audio = ctx;
      const data = new Uint8Array(an.frequencyBinCount);
      const g = this.wave.getContext('2d');
      const color = getComputedStyle(document.documentElement).getPropertyValue('--prio-critical');
      const draw = () => {
        if (!this.audio) return;
        an.getByteTimeDomainData(data);
        g.clearRect(0, 0, this.wave.width, this.wave.height);
        g.strokeStyle = color; g.lineWidth = 2; g.beginPath();
        for (let k = 0; k < data.length; k++) {
          const x = k / (data.length - 1) * this.wave.width, y = data[k] / 255 * this.wave.height;
          k ? g.lineTo(x, y) : g.moveTo(x, y);
        }
        g.stroke();
        requestAnimationFrame(draw);
      };
      draw();
    } catch { /* waveform is optional */ }
  }

  stopWave() {
    this.stream?.getTracks().forEach(t => t.stop());
    this.audio?.close();
    this.audio = null;
    this.drawIdle();
  }

  drawIdle() {
    const g = this.wave.getContext('2d');
    g.clearRect(0, 0, this.wave.width, this.wave.height);
    g.strokeStyle = getComputedStyle(document.documentElement).getPropertyValue('--border-strong');
    g.beginPath(); g.moveTo(0, this.wave.height / 2); g.lineTo(this.wave.width, this.wave.height / 2); g.stroke();
  }
}

export async function loadScenarios(select) {
  const list = await api('/api/scenarios');
  select.replaceChildren(...list.map(s => el('option', { value: s.name, title: s.description }, s.title)));
}
