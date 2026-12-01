// Settings remembered in this browser (localStorage). Missing or broken storage falls back to defaults.
const KEY = 'dispatch.prefs.v1';
const DEFAULTS = {
  theme: 'dark', heat: false, routes: true, circles: true, sound: false, lang: 'en-IN', quickType: 'ACCIDENT',
  samplesOpen: false, voice: 'auto', queueCritical: false, queueUnassigned: false, queueType: '', unitFilter: 'all', onboardingSeen: false,
};
let cache;

function load() {
  if (cache) return cache;
  try { cache = { ...DEFAULTS, ...JSON.parse(localStorage.getItem(KEY) || '{}') }; } catch { cache = { ...DEFAULTS }; }
  return cache;
}

export const prefs = {
  get(k) { return load()[k]; },
  set(k, v) {
    load()[k] = v;
    try { localStorage.setItem(KEY, JSON.stringify(cache)); } catch { /* private mode: keep in memory */ }
  },
};
