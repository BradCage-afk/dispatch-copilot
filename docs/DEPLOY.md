# Deploying Dispatch Copilot

## Why not Vercel (or Netlify)

Vercel runs short-lived serverless functions and static files. This app needs:

- **A long-running JVM.** The simulation clock ticks every second inside the server.
- **Server-Sent Events.** These are open connections that last as long as the dashboard is open.
- **A database file on disk.** H2 writes to `data/`, which must survive restarts.

None of these fit a serverless platform. The dashboard could be hosted on Vercel, but it would still need the Java server running somewhere else. You need a host that runs a container or a VM.

## Options, best first

| Option | Cost | Setup | Microphone works | Good for |
|---|---|---|---|---|
| **Cloudflare quick tunnel** from the machine already running it | Free, no account | 1 command | Yes (HTTPS) | Demo day, viva, sharing a link for a few hours |
| **Fly.io** (Docker + volume) | About $3–6/month for a 1 GB VM | 5 commands | Yes | An always-on public link |
| **Oracle Cloud Always Free** ARM VM | Free | 30–60 minutes (VM, firewall, Caddy for HTTPS) | Yes | Always-on and free, if you don't mind setting up a server |
| Railway | Trial credit, then pay as you go | Connect the GitHub repo | Yes | An alternative to Fly |

Voice input needs HTTPS, or `localhost`. Browsers block the microphone on plain `http://` addresses. All of the options above give you HTTPS.

## 1. Demo day: Cloudflare quick tunnel (recommended for the presentation)

On the machine where `./start.sh` already runs:

```sh
./tunnel.sh         # prints https://<random>.trycloudflare.com and keeps running after you log out
./tunnel.sh stop    # close it
```

- `cloudflared` is downloaded once to `~/.local/bin/cloudflared` from https://github.com/cloudflare/cloudflared/releases.
- You get a new link each time the tunnel starts, and the link dies when you stop it. Run `cat tunnel.url` to see the current one.
- The app keeps listening on localhost only. The tunnel is the only way in.
- Anyone with the link can use the dashboard, including Reset. Share it only with the evaluators, or start the app with `DISPATCH_PASSWORD=... ./start.sh`.
- Quick tunnels hold back Server-Sent Events. The dashboard notices within 6 seconds and polls `/api/events` every second instead, so everything still updates live. A buffering college proxy is handled the same way.

### A permanent link on your Cloudflare account (free, no domain)

A quick tunnel gets a new random link every time it starts. A small Worker (`cloudflare/worker.js`) gives you a fixed
`https://dispatch-copilot.<your-subdomain>.workers.dev` address that forwards to whatever the current tunnel link is.

One-time setup:

1. In the Cloudflare dashboard, open **Workers & Pages** once. If it asks, choose your `workers.dev` subdomain.
2. Go to **My Profile → API Tokens → Create Token**, use the **Edit Cloudflare Workers** template, set **Account Resources** to your account and **Zone Resources** to "All zones", then create it and copy the token.
3. On the server (in PuTTY), save the token without it showing on screen:
   ```sh
   mkdir -p ~/.config/dispatch-copilot && read -rs T && printf 'CLOUDFLARE_API_TOKEN=%s\n' "$T" > ~/.config/dispatch-copilot/cloudflare.env && chmod 600 ~/.config/dispatch-copilot/cloudflare.env; unset T
   ```
   Paste the token and press Enter.

From then on, `./tunnel.sh` also updates the Worker and prints the permanent link (saved in `worker.url`).
Run `./tunnel.sh worker` to re-point it without restarting the tunnel. While the tunnel is down, the permanent link
shows a short "offline" page.

## 2. Always on: Fly.io

```sh
curl -L https://fly.io/install.sh | sh            # install flyctl
fly auth signup                                    # or: fly auth login
fly launch --no-deploy --copy-config --name <pick-a-name>
fly volumes create dispatch_data --size 1 --region sin
fly secrets set DISPATCH_PASSWORD=<choose-one>     # browser asks for it once; any user name
fly deploy
```

- The site is then at `https://<pick-a-name>.fly.dev`.
- `fly.toml` keeps one 1 GB machine always running, so the simulation clock never freezes. It also stores the database on the volume and checks `/api/health`.

## 3. Run the container anywhere

```sh
docker build -t dispatch-copilot .     # or: podman build
docker run -d -p 8085:8085 -v dispatch-data:/app/data -e DISPATCH_PASSWORD=<choose-one> dispatch-copilot
```

The image includes the Whisper speech model (about 145 MB), so voice input works in Brave and Firefox with no extra step.

## Password

The app has no user accounts. If `DISPATCH_PASSWORD` is set, every page and API call needs that password through HTTP Basic auth: the browser asks once, and any user name works. `/api/health` stays open so the host can check the server is alive. Leave the variable unset when running locally.
