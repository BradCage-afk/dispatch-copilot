// Built-in voice input for browsers without a speech service (Brave, Firefox, Chromium): records the microphone,
// resamples to 16 kHz and transcribes with Whisper running in a Web Worker in this browser. Audio never leaves the
// computer; the model is served by our server from /asr (downloaded once by tools/get-speech-model.sh).
import { api } from './api.js';

const LANG = { 'en-IN': 'english', 'hi-IN': 'hindi', 'kn-IN': 'kannada' };
const MAX_SECONDS = 30;          // one Whisper window

let worker = null;
let status = null;
let nextId = 1;
const pending = new Map();
const progress = new Set();

/** {available, model, downloadMB, hint}; cached after the first call. */
export async function whisperStatus() {
  if (!status) status = await api('/api/speech/status').catch(() => ({ available: false, hint: 'Speech status unavailable.' }));
  return status;
}

function getWorker() {
  if (worker) return worker;
  worker = new Worker('js/asr-worker.js', { type: 'module' });
  worker.onmessage = (e) => {
    const d = e.data;
    if (d.type === 'progress') { progress.forEach(f => f(d)); return; }
    const p = pending.get(d.id);
    if (!p) return;
    pending.delete(d.id);
    if (d.type === 'result') p.resolve(d); else p.reject(new Error(d.message || 'transcription failed'));
  };
  worker.onerror = () => {
    for (const p of pending.values()) p.reject(new Error('The speech worker could not start.'));
    pending.clear();
    worker = null;
  };
  return worker;
}

/** Transcribes 16 kHz mono audio; onProgress gets {file, loaded, total} while the model downloads (first use). */
export async function transcribe(audio, speechLang, onProgress) {
  const s = await whisperStatus();
  if (!s.available) throw new Error(s.hint || 'The built-in speech model is not installed.');
  const id = nextId++;
  if (onProgress) progress.add(onProgress);
  try {
    return await new Promise((resolve, reject) => {
      pending.set(id, { resolve, reject });
      getWorker().postMessage({ type: 'transcribe', id, model: s.model, audio, language: LANG[speechLang] || 'english' }, [audio.buffer]);
    });
  } finally {
    if (onProgress) progress.delete(onProgress);
  }
}

/** Records the microphone until stop(); stop() resolves to Float32Array samples at 16 kHz. */
export class Recorder {
  async start(onLevel) {
    this.stream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true } });
    this.ctx = new AudioContext();
    const src = this.ctx.createMediaStreamSource(this.stream);
    this.analyser = this.ctx.createAnalyser();
    this.analyser.fftSize = 256;
    src.connect(this.analyser);
    // ScriptProcessor is deprecated but works in every browser without a separate worklet file.
    this.proc = this.ctx.createScriptProcessor(4096, 1, 1);
    this.chunks = [];
    this.proc.onaudioprocess = (e) => {
      this.chunks.push(new Float32Array(e.inputBuffer.getChannelData(0)));
      if (this.seconds() >= MAX_SECONDS && this.onLimit) this.onLimit();
    };
    src.connect(this.proc);
    this.proc.connect(this.ctx.destination);
    this.startedAt = performance.now();
    if (onLevel) onLevel(this.analyser);
  }

  seconds() { return (performance.now() - this.startedAt) / 1000; }

  async stop() {
    this.proc.disconnect();
    this.stream.getTracks().forEach(t => t.stop());
    const rate = this.ctx.sampleRate;
    await this.ctx.close();
    const total = this.chunks.reduce((n, c) => n + c.length, 0);
    if (!total) return new Float32Array(0);
    const all = new Float32Array(total);
    let at = 0;
    for (const c of this.chunks) { all.set(c, at); at += c.length; }
    if (rate === 16000) return all;
    const off = new OfflineAudioContext(1, Math.ceil(total * 16000 / rate), 16000);   // resample for Whisper
    const buf = off.createBuffer(1, total, rate);
    buf.copyToChannel(all, 0);
    const node = off.createBufferSource();
    node.buffer = buf;
    node.connect(off.destination);
    node.start();
    return (await off.startRendering()).getChannelData(0);
  }
}

/** True in Brave, which exposes the speech API but has no speech service behind it. */
export function isBrave() { return !!(navigator.brave && typeof navigator.brave.isBrave === 'function'); }
