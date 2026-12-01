// Input panel: typed or spoken reports, waveform, streaming (partial) extraction preview, samples, scenarios.
import { api, post } from './api.js';
import { el, confChip, PRIO, TYPE_ICON, toast } from './util.js';
import { prefs } from './prefs.js';
import { Recorder, transcribe, whisperStatus, isBrave } from './whisper.js';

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

/** Plain-language explanations of Web Speech API error codes. */
const MIC_ERRORS = {
  'not-allowed': ['Microphone blocked', 'Allow the microphone: click the icon at the left of the address bar, set Microphone to Allow, reload, then try again.'],
  'service-not-allowed': ['Speech service blocked', 'The browser refused its speech service. In Chrome or Edge this usually means the microphone permission is blocked for this page.'],
  'audio-capture': ['No microphone found', 'No working microphone was found. Plug one in or pick it in your system sound settings, then try again.'],
  'network': ['Speech service unreachable', 'Chrome and Edge send audio to their online speech service. It could not be reached: check your internet, and note that Brave and some office networks block it.'],
  'language-not-supported': ['Language not supported', 'This browser cannot recognise {lang}. Try English, or type the report.'],
  'no-speech': ['Didn’t hear anything', 'No speech was detected. Check the right microphone is selected and try again.'],
  'aborted': ['Voice input stopped', 'Recognition was stopped.'],
};

export class InputPanel {
  constructor({ onPreview, onCommitted }) {
    this.onPreview = onPreview; this.onCommitted = onCommitted;
    this.box = document.getElementById('msg');
    this.interim = document.getElementById('interim');
    this.preview = document.getElementById('preview');
    this.wave = document.getElementById('wave');
    this.mic = document.getElementById('mic');
    this.lang = document.getElementById('lang');
    this.lang.value = prefs.get('lang');
    this.lang.addEventListener('change', () => prefs.set('lang', this.lang.value));
    this.session = null;
    this.partialTimer = null;
    this.lastPartial = '';
    this.shown = new Set();

    document.getElementById('send').addEventListener('click', () => this.send());
    this.box.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); this.send(); } });
    this.box.addEventListener('input', () => this.partial(this.box.value));
    this.mic.addEventListener('click', () => this.toggleMic());

    const chips = document.getElementById('samples');
    const list = el('span', { class: 'sample-list' });
    for (const [tag, text] of SAMPLES) {
      list.append(el('button', { class: 'sample', title: text, onclick: () => { this.box.value = text; this.partial(text); this.box.focus(); } }, `${tag} · ${text}`));
    }
    const toggle = el('button', { class: 'btn small', 'aria-expanded': 'false', onclick: () => setOpen(!prefs.get('samplesOpen')) });
    const setOpen = (open) => {
      prefs.set('samplesOpen', open);
      list.classList.toggle('hidden', !open);
      toggle.setAttribute('aria-expanded', String(open));
      toggle.textContent = open ? 'Samples ▴' : 'Samples ▾';
    };
    chips.append(toggle, list);
    setOpen(prefs.get('samplesOpen'));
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
    document.body.classList.add('previewing');   // the quick-report button would cover the preview
  }

  hidePreview() { this.preview.classList.add('hidden'); document.body.classList.remove('previewing'); this.onPreview && this.onPreview(null); this.lastPartial = ''; }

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
  /** Picks the voice engine: the browser's speech service (Chrome, Edge) or the built-in Whisper model (any browser). */
  async voiceEngine() {
    const pref = prefs.get('voice') || 'auto';
    if (pref !== 'auto') return pref;
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (SR && !isBrave() && window.isSecureContext) return 'browser';
    return (await whisperStatus()).available ? 'whisper' : 'browser';
  }

  async toggleMic() {
    if (this.recorder) { this.stopWhisper(); return; }
    if (this.rec) { this.rec.stop(); return; }
    if (this.transcribing) return;
    if (await this.voiceEngine() === 'whisper') { this.startWhisper(); return; }
    this.startBrowserSpeech();
  }

  // ---------------------------------------------------------------- built-in Whisper
  async startWhisper() {
    if (!navigator.mediaDevices?.getUserMedia) {
      toast('Microphone unavailable', 'Open the dashboard as http://localhost:8085 (through the SSH tunnel) so the browser allows the microphone.', 'warn');
      return;
    }
    const rec = new Recorder();
    try {
      await rec.start((analyser) => this.drawLevel(analyser));
    } catch (e) {
      toast(e.name === 'NotAllowedError' ? 'Microphone blocked' : 'No microphone',
        e.name === 'NotAllowedError' ? 'Allow the microphone from the icon at the left of the address bar, then try again.'
          : 'No working microphone was found.', 'error');
      return;
    }
    this.recorder = rec;
    rec.onLimit = () => this.stopWhisper();
    this.mic.classList.add('rec');
    this.mic.setAttribute('aria-pressed', 'true');
    this.newSession();
    const langName = this.lang.selectedOptions[0].textContent;
    const tick = () => {
      if (this.recorder !== rec) return;
      this.interim.textContent = `Recording (${langName}, built-in model) ${Math.floor(rec.seconds())} s… click the mic to stop`;
      setTimeout(tick, 250);
    };
    tick();
  }

  async stopWhisper() {
    const rec = this.recorder;
    this.recorder = null;
    this.mic.classList.remove('rec');
    this.mic.setAttribute('aria-pressed', 'false');
    this.levelOn = false;
    this.drawIdle();
    if (rec.seconds() < 0.6) { rec.stop(); this.interim.textContent = ''; return; }
    const audio = await rec.stop();
    this.transcribing = true;
    this.interim.textContent = 'Transcribing…';
    try {
      const r = await transcribe(audio, this.lang.value, (p) => {
        this.interim.textContent = `Loading the speech model (first time only): ${Math.round(100 * p.loaded / p.total)}%`;
      });
      this.interim.textContent = '';
      if (!r.text) { toast('Didn’t catch anything', 'Nothing was recognised. Speak a little louder and try again.', 'info'); return; }
      this.box.value = r.text;
      this.partial(r.text);
      this.send();
    } catch (e) {
      this.interim.textContent = '';
      toast('Voice input failed', e.message, 'error');
    } finally {
      this.transcribing = false;
    }
  }

  drawLevel(an) {
    this.levelOn = true;
    const data = new Uint8Array(an.frequencyBinCount);
    const g = this.wave.getContext('2d');
    const color = getComputedStyle(document.documentElement).getPropertyValue('--prio-critical');
    const draw = () => {
      if (!this.levelOn) return;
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
  }

  // ---------------------------------------------------------------- browser speech service (Chrome, Edge)
  async startBrowserSpeech() {
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SR) {
      toast('Voice input not supported here', 'This browser has no speech recognition. Choose Settings → Voice input → Built-in Whisper.', 'warn');
      return;
    }
    if (!window.isSecureContext) {
      toast('Microphone needs a secure page', 'Open the dashboard as http://localhost:8085 (through the SSH tunnel), not by IP address.', 'warn');
      return;
    }
    const rec = new SR();
    rec.lang = this.lang.value;
    rec.interimResults = true;
    rec.continuous = true;
    let finalText = '', heard = false, failed = false;
    const langName = this.lang.selectedOptions[0].textContent;
    this.newSession();
    let started = false;
    rec.onstart = () => { started = true; this.interim.textContent = `Listening (${langName})… click the mic again to stop`; };
    rec.onaudiostart = () => this.startWave();   // open the waveform only once recognition owns the mic
    rec.onresult = (e) => {
      heard = true;
      let interim = '';
      for (let k = e.resultIndex; k < e.results.length; k++) {
        const r = e.results[k];
        if (r.isFinal) finalText += r[0].transcript + ' ';
        else interim += r[0].transcript;
      }
      this.box.value = (finalText + interim).trim();
      this.interim.textContent = interim ? `… ${interim}` : 'Listening…';
      this.partial(this.box.value);
    };
    rec.onerror = (e) => {
      failed = true;
      const [title, text] = MIC_ERRORS[e.error] || ['Voice input stopped', `The browser reported "${e.error}".`];
      toast(title, text.replace('{lang}', langName), e.error === 'no-speech' || e.error === 'aborted' ? 'info' : 'error');
    };
    rec.onend = () => {
      this.rec = null;
      this.mic.classList.remove('rec');
      this.mic.setAttribute('aria-pressed', 'false');
      this.stopWave();
      this.interim.textContent = '';
      if (heard && this.box.value.trim()) this.send();
      else if (!failed) toast('Didn’t catch anything', 'Nothing was recognised. Check the right microphone is selected and speak a little louder.', 'info');
    };
    try {
      rec.start();
    } catch (err) {
      toast('Could not start voice input', String(err.message || err), 'error');
      return;
    }
    this.interim.textContent = 'Starting microphone…';
    // Some browsers (Chromium, Brave, Opera, Vivaldi) expose the API but have no speech service behind it:
    // recognition then never starts and never errors. Detect that instead of hanging silently.
    setTimeout(() => {
      if (started || this.rec !== rec) return;
      failed = true;
      try { rec.abort(); } catch { /* already stopped */ }
      whisperStatus().then((ws) => {
        if (ws.available) {
          toast('This browser has no speech service', 'Switching to the built-in Whisper model, which works in every browser. Click the mic again.', 'warn');
          prefs.set('voice', 'whisper');
          document.dispatchEvent(new CustomEvent('voice-engine-changed'));
        } else {
          toast('Voice input not available in this browser',
            'The speech service did not respond. Use Chrome or Edge, or install the built-in model on the server (tools/get-speech-model.sh), or type the report.', 'error');
        }
      });
    }, 5000);
    this.rec = rec;
    this.mic.classList.add('rec');
    this.mic.setAttribute('aria-pressed', 'true');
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
