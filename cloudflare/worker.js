// Permanent public address for the dashboard: forwards every request to the current tunnel link (ORIGIN), which
// tunnel.sh updates each time the tunnel starts. Nothing is stored here; passwords (DISPATCH_PASSWORD) pass through.
export default {
  async fetch(request, env) {
    const origin = (env.ORIGIN || '').replace(/\/$/, '');
    if (!origin) return offline('No tunnel is registered yet.');
    const url = new URL(request.url);
    const target = origin + url.pathname + url.search;
    const headers = new Headers(request.headers);
    headers.delete('host');
    try {
      const res = await fetch(target, {
        method: request.method,
        headers,
        body: ['GET', 'HEAD'].includes(request.method) ? undefined : request.body,
        redirect: 'manual',
      });
      if (res.status === 530 || res.status === 1033) return offline('The server is not running right now.');
      const out = new Response(res.body, res);            // streams the body through
      const loc = res.headers.get('location');
      if (loc && loc.startsWith(origin)) out.headers.set('location', loc.replace(origin, url.origin));
      return out;
    } catch {
      return offline('The server is not reachable right now.');
    }
  },
};

function offline(why) {
  const html = `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Dispatch Copilot is offline</title>
<body style="font-family:system-ui,sans-serif;background:#0b111c;color:#e8edf4;display:grid;place-items:center;min-height:100vh;margin:0">
<div style="max-width:32rem;padding:2rem"><h1 style="font-size:1.6rem">Dispatch Copilot is offline</h1>
<p style="color:#a7b3c6">${why} On the server, run <code>./start.sh</code> and then <code>./tunnel.sh</code>, and reload this page.</p></div>`;
  return new Response(html, { status: 503, headers: { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store' } });
}
