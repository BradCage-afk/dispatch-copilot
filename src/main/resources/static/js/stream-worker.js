// SharedWorker: holds ONE live-update connection for every dashboard tab of this browser and fans events out.
// (Browsers allow only ~6 connections per server over HTTP/1.1; one per tab used to starve requests.)
let es = null;
const ports = new Set();
const names = new Set();

function broadcast(msg) { for (const p of ports) { try { p.postMessage(msg); } catch { ports.delete(p); } } }

function attach(name) { es.addEventListener(name, (ev) => broadcast({ type: 'event', name, data: ev.data })); }

function ensure() {
  if (es) return;
  es = new EventSource('/api/stream');
  es.onopen = () => broadcast({ type: 'open' });
  es.onerror = () => broadcast({ type: 'error' });
  for (const n of names) attach(n);
}

onconnect = (e) => {
  const port = e.ports[0];
  ports.add(port);
  port.onmessage = (m) => {
    const d = m.data || {};
    if (d.type === 'sub' && !names.has(d.name)) { names.add(d.name); if (es) attach(d.name); }
    if (d.type === 'bye') {
      ports.delete(port);
      if (!ports.size && es) { es.close(); es = null; }
    }
  };
  port.start();
  ensure();
  if (es.readyState === 1) port.postMessage({ type: 'open' });   // already connected: tell the new tab to sync
};
