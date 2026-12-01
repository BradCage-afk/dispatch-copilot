// Thin fetch wrapper: JSON in, JSON out, readable errors, and a timeout so a stuck request never fails silently.
const TIMEOUT_MS = 15_000;

export async function api(path, opts = {}) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), opts.timeout || TIMEOUT_MS);
  const init = { headers: { 'content-type': 'application/json' }, ...opts, signal: ctl.signal };
  if (opts.body && typeof opts.body !== 'string') init.body = JSON.stringify(opts.body);
  let res;
  try {
    res = await fetch(path, init);
  } catch (e) {
    if (e.name === 'AbortError') {
      throw new Error('The server did not answer in time. Too many dashboard tabs open can block requests: close the extra tabs and try again.');
    }
    throw new Error('Cannot reach the server. Check that the app (and your SSH tunnel) is running.');
  } finally {
    clearTimeout(timer);
  }
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = null; }
  if (!res.ok) throw new Error((data && data.message) || res.statusText || `HTTP ${res.status}`);
  return data;
}
export const post = (path, body) => api(path, { method: 'POST', body: body || {} });
export const patch = (path, body) => api(path, { method: 'PATCH', body });
