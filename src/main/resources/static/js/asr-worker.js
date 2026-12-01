// Speech recognition worker: runs Whisper in the browser (transformers.js on WebAssembly) so voice input works in
// any browser, including Brave and Firefox, which have no built-in speech service. Audio never leaves the computer;
// the model files are served by our own server from /asr (downloaded once by tools/get-speech-model.sh).
import { pipeline, env } from '/asr/lib/transformers.min.js';

env.allowLocalModels = true;
env.allowRemoteModels = false;
env.localModelPath = '/asr/models/';
env.backends.onnx.wasm.wasmPaths = '/asr/lib/';

let asr = null;

async function load(model) {
  if (asr) return asr;
  asr = await pipeline('automatic-speech-recognition', model, {
    device: 'wasm',
    dtype: { encoder_model: 'q8', decoder_model_merged: 'q8' },
    progress_callback: (p) => {
      if (p.status === 'progress' && p.total) self.postMessage({ type: 'progress', file: p.file, loaded: p.loaded, total: p.total });
    },
  });
  return asr;
}

self.onmessage = async (e) => {
  const { type, id, model, audio, language } = e.data;
  try {
    if (type === 'load') {
      await load(model);
      self.postMessage({ type: 'ready' });
    } else if (type === 'transcribe') {
      const t0 = performance.now();
      const run = await load(model);
      const out = await run(audio, { language, task: 'transcribe', chunk_length_s: 30 });
      self.postMessage({ type: 'result', id, text: (out.text || '').trim(), ms: Math.round(performance.now() - t0) });
    }
  } catch (err) {
    self.postMessage({ type: 'error', id, message: String(err && err.message || err) });
  }
};
