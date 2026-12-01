// The page's live updates (Server-Sent Events), shared by every view.
// Browsers allow only ~6 connections per server over HTTP/1.1 and an open EventSource holds one for good, so all tabs
// of this browser share ONE connection through a SharedWorker. Where SharedWorker is unavailable, each tab opens one
// connection and releases it while the tab stays hidden.
const HIDDEN_GRACE_MS = 10_000;
const handlers = new Map();      // event name -> Set of callbacks
const lifecycle = { open: new Set(), error: new Set() };
let mode = null;                 // 'shared' or 'tab'
let port = null;
let es = null;
let hideTimer = null;

function deliver(name, raw) {
  let data;
  try { data = JSON.parse(raw); } catch { return; }
  handlers.get(name)?.forEach(f => f(data));
}

function subscribeRemote(name) {
  if (mode === 'shared') port.postMessage({ type: 'sub', name });
  else if (es) es.addEventListener(name, (e) => deliver(name, e.data));
}

/** Subscribes to a named server event. */
export function on(name, fn) {
  if (!handlers.has(name)) { handlers.set(name, new Set()); if (mode) subscribeRemote(name); }
  handlers.get(name).add(fn);
}

/** Connection state callbacks: 'open' (also after every reconnect) or 'error' (dropped or closed). */
export function onState(kind, fn) { lifecycle[kind].add(fn); }

function startShared() {
  const w = new SharedWorker('js/stream-worker.js', { name: 'dispatch-stream' });
  port = w.port;
  port.onmessage = (m) => {
    const d = m.data;
    if (d.type === 'event') deliver(d.name, d.data);
    else if (d.type === 'open') lifecycle.open.forEach(f => f());
    else if (d.type === 'error') lifecycle.error.forEach(f => f());
  };
  port.start();
  mode = 'shared';
  for (const name of handlers.keys()) subscribeRemote(name);
  window.addEventListener('pagehide', () => port.postMessage({ type: 'bye' }));
}

function connectTab() {
  if (es) return;
  es = new EventSource('/api/stream');
  es.onopen = () => lifecycle.open.forEach(f => f());
  es.onerror = () => lifecycle.error.forEach(f => f());
  for (const name of handlers.keys()) es.addEventListener(name, (e) => deliver(name, e.data));
}

function disconnectTab() {
  if (!es) return;
  es.close();
  es = null;
  lifecycle.error.forEach(f => f());
}

function startPerTab() {
  mode = 'tab';
  connectTab();
  document.addEventListener('visibilitychange', () => {
    clearTimeout(hideTimer);
    if (document.hidden) hideTimer = setTimeout(disconnectTab, HIDDEN_GRACE_MS);
    else connectTab();
  });
  window.addEventListener('pagehide', disconnectTab);
}

export function start() {
  if (mode) return;
  try {
    if (typeof SharedWorker === 'function') { startShared(); return; }
  } catch { /* blocked (e.g. some privacy modes): fall back */ }
  startPerTab();
}
