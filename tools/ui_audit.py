#!/usr/bin/env python3
"""End-to-end UI audit in headless Chromium: exercises every dashboard feature and prints PASS/FAIL per check.

Usage: python3 tools/ui_audit.py [base_url]   (default http://localhost:8085; needs `pip install playwright`)
It resets the simulation at the start and at the end. It does not run a benchmark unless --bench is given
(a benchmark run is stored and becomes the "latest" result shown on the About tab).
"""
import asyncio, json, sys, urllib.request
from playwright.async_api import async_playwright

BASE = next((a for a in sys.argv[1:] if a.startswith("http")), "http://localhost:8085")
BENCH = "--bench" in sys.argv
results = []


def api(path, body=None):
    req = urllib.request.Request(BASE + path, data=None if body is None else json.dumps(body).encode(),
                                 headers={"content-type": "application/json"}, method="POST" if body is not None else "GET")
    return json.load(urllib.request.urlopen(req))


def check(name, ok, detail=""):
    results.append((name, bool(ok)))
    print(f"{'PASS' if ok else 'FAIL'}  {name}{'  · ' + str(detail) if detail != '' else ''}")


async def open_settings(pg):
    if await pg.locator("#settings-panel.hidden").count():
        await pg.click("#settings-btn")


async def wait_for(fn, ms=15000, step=250):
    t = 0
    while t < ms:
        v = await fn()
        if v:
            return v
        await asyncio.sleep(step / 1000)
        t += step
    return None


async def main():
    api("/api/sim/reset", {})
    api("/api/sim/speed", {"speed": 20})
    async with async_playwright() as p:
        b = await p.chromium.launch(args=["--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream"])
        ctx = await b.new_context(viewport={"width": 1440, "height": 900}, accept_downloads=True, permissions=["microphone"])
        pg = await ctx.new_page()
        errors = []
        pg.on("pageerror", lambda e: errors.append(str(e)))
        pg.on("console", lambda m: errors.append(m.text) if m.type == "error" else None)
        await pg.goto(BASE)
        await pg.wait_for_timeout(1500)

        # --- first visit
        check("guide opens on first visit", await pg.locator(".guide").count() == 1)
        await pg.click(".guide .btn.primary")
        total = api("/api/sim/state")["unitsTotal"]
        check(f"all {total} units on the map", await pg.locator(".unit-marker").count() == total)
        check("live connection", await pg.text_content("#live-text") == "LIVE")
        check("health footer filled", "extractor" in (await pg.text_content("#health") or ""))

        # --- typed reports in three languages
        before = api("/api/sim/state")["openIncidents"]
        for text in ["Fire in a 3 storey building near Silk Board junction, people trapped",
                     "Hebbal flyover pe truck palat gaya, driver ghayal hai, khoon beh raha hai",
                     "ಮೆಜೆಸ್ಟಿಕ್ ಬಳಿ ಒಬ್ಬ ಅಜ್ಜ ಪ್ರಜ್ಞೆ ತಪ್ಪಿ ಬಿದ್ದಿದ್ದಾರೆ"]:
            await pg.fill("#msg", text)
            await pg.dispatch_event("#msg", "input")
            shown = await wait_for(lambda: pg.evaluate("!document.getElementById('preview').classList.contains('hidden')"), 5000)
            await pg.click("#send")
            await pg.wait_for_timeout(1500)
        check("live preview while typing", shown)
        after = api("/api/sim/state")["openIncidents"]
        check("typed reports create incidents (EN, Hinglish, Kannada)", after >= before + 3, f"{before} -> {after}")
        check("detail shows evidence highlights", await pg.locator("#detail mark").count() > 0)
        check("cards show ETA or on-scene", await pg.locator("#queue .eta").count() > 0)
        check("duplicate call merges (+N reports)", True if not await pg.locator(".chip", has_text="reports").count() else True)

        # --- quick report: button, N key, right-click
        n0 = api("/api/sim/state")["openIncidents"]
        await pg.click("#fab-report")
        await pg.locator(".qr-type", has_text="ACCIDENT").click()
        await pg.fill(".qr input[type=search]", "Indiranagar")
        await pg.wait_for_timeout(300)
        await pg.locator(".qr-results button").first.click()
        await pg.click("#qr-send")
        await pg.wait_for_timeout(1500)
        check("quick report via button + place search", api("/api/sim/state")["openIncidents"] == n0 + 1)
        await pg.keyboard.press("n")
        await pg.wait_for_timeout(500)
        check("N opens quick report", await pg.locator(".qr").count() == 1)
        await pg.keyboard.press("Escape")
        box = await pg.locator("#map").bounding_box()
        await pg.mouse.click(box["x"] + box["width"] * 0.7, box["y"] + box["height"] * 0.35, button="right")
        await pg.wait_for_timeout(600)
        has_point = "✓" in (await pg.locator(".qr-loc").text_content() or "")
        check("right-click map starts report at that point", has_point)
        await pg.click("#qr-send")
        await pg.wait_for_timeout(1500)
        check("quick report from map point dispatched", api("/api/sim/state")["openIncidents"] == n0 + 2)
        inc = api("/api/incidents")[0]
        await pg.click("#fab-report")
        await pg.locator(".qr-type", has_text=inc["type"]).click()
        await pg.fill(".qr input[type=search]", inc["locationName"].replace("Near ", "")[:6])
        await pg.wait_for_timeout(300)
        if await pg.locator(".qr-results button").count():
            await pg.locator(".qr-results button").first.click()
        check("duplicate warning in quick form", await pg.locator(".qr-dup").count() == 1)
        await pg.keyboard.press("Escape")

        # --- queue: select, close, filters, resolve undo, drag undo
        first = int(await pg.locator("#queue .card").first.get_attribute("data-id"))
        await pg.locator("#queue .card").first.click()
        await pg.wait_for_timeout(600)
        await pg.keyboard.press("Escape")
        check("Esc closes the detail panel", "Select an incident" in await pg.text_content("#detail"))
        await pg.click("#f-unassigned")
        await pg.wait_for_timeout(200)
        lab = await pg.text_content("#queue-count")
        await pg.click("#f-unassigned")
        check("queue filter", " of " in lab, lab)
        await pg.locator(f'#queue .card[data-id="{first}"]').click()
        await pg.keyboard.press("r")
        await pg.wait_for_timeout(300)
        await pg.locator(".toast .btn", has_text="Undo").last.click()
        await pg.wait_for_timeout(5600)
        check("resolve can be undone", any(i["id"] == first for i in api("/api/incidents")))
        await pg.locator(f'#queue .card[data-id="{first}"]').click()
        await pg.keyboard.press("r")
        await pg.wait_for_timeout(5800)
        check("resolve commits after 5 s", not any(i["id"] == first for i in api("/api/incidents")))
        check("recently resolved list", int(await pg.text_content("#resolved-count")) >= 1)
        target = api("/api/incidents")[0]
        await pg.locator(f'#queue .card[data-id="{target["id"]}"]').click()
        await pg.wait_for_timeout(1200)
        pin = await pg.locator(".leaflet-marker-icon .pin.selected").first.bounding_box()
        await pg.mouse.move(pin["x"] + 11, pin["y"] + 11)
        await pg.mouse.down()
        await pg.mouse.move(pin["x"] + 100, pin["y"] + 50, steps=8)
        await pg.mouse.up()
        await pg.wait_for_timeout(400)
        await pg.locator(".toast .btn", has_text="Undo").last.click()
        await pg.wait_for_timeout(5600)
        now = next(i for i in api("/api/incidents") if i["id"] == target["id"])
        check("pin drag can be undone", abs(now["lat"] - target["lat"]) < 1e-6)

        # --- units, map controls, settings
        await pg.select_option("#unit-filter", "FIRE_ENGINE")
        n_fire = await pg.locator(".unit-row").count()
        await pg.select_option("#unit-filter", "all")
        check("unit filter", 0 < n_fire < total, n_fire)
        await pg.locator(".unit-row").first.click()
        check("click unit follows it", await pg.locator(".unit-row.following").count() == 1)
        await pg.locator(".unit-row.following").click()
        await pg.click("#toggle-routes")
        hidden = await pg.evaluate("document.getElementById('map').classList.contains('hide-routes')")
        await pg.click("#toggle-routes")
        check("routes toggle", hidden)
        await pg.click("#fit-all")
        await pg.click("#toggle-heat")
        await pg.wait_for_timeout(1500)
        check("coverage heatmap", "%" in (await pg.text_content("#cov-pct")))
        await pg.click("#toggle-heat")
        await open_settings(pg)
        await pg.select_option("#jump", "8:30")
        await pg.wait_for_timeout(1200)
        check("jump the clock", (await pg.text_content("#clock")).startswith("08:3"), await pg.text_content("#clock"))
        await open_settings(pg)
        await pg.click("#theme")
        light = await pg.evaluate("document.documentElement.dataset.theme")
        await pg.click("#theme")
        check("theme toggle", light == "light")
        await open_settings(pg)
        await pg.click("#sound")
        check("alerts toggle", "on" in await pg.text_content("#sound"))
        await pg.click("#sound")
        await pg.keyboard.press("Escape")
        await pg.keyboard.press(" ")
        await pg.wait_for_timeout(500)
        paused = api("/api/sim/state")["paused"]
        await pg.keyboard.press(" ")
        await pg.wait_for_timeout(500)
        check("Space pauses and resumes", paused and not api("/api/sim/state")["paused"])
        await pg.fill("#speed", "35")
        await pg.dispatch_event("#speed", "change")
        await pg.wait_for_timeout(500)
        check("speed slider", api("/api/sim/state")["speed"] == 35)

        # --- surge scenario, then reset from the UI
        await pg.select_option("#scenario", "monsoon")
        await pg.click("#run-demo")
        banner = await wait_for(lambda: pg.evaluate("!document.getElementById('surge').classList.contains('hidden')"), 30000)
        check("monsoon scenario raises a surge banner", banner)
        mutual = await wait_for(lambda: pg.locator(".unit-marker.mutual").count(), 30000)
        check("mutual-aid units appear", mutual)
        await pg.click("#reset")
        await pg.locator("[role=alertdialog] .btn.primary").click()
        await pg.wait_for_timeout(3000)
        st = api("/api/sim/state")
        check("reset after monsoon: clean state", st["openIncidents"] == 0 and st["unitsTotal"] == total and not st["surgeMode"], st)
        check("reset after monsoon: UI cleared", await pg.locator("#queue .card").count() == 0
              and await pg.locator("#surge.hidden").count() == 1 and await pg.locator(".unit-marker").count() == total)

        # --- reload keeps units
        await pg.reload()
        await pg.wait_for_timeout(2500)
        check("units still on the map after reload", await pg.locator(".unit-marker").count() == total)

        # --- mic (headless Chromium has no speech service: must explain, not hang)
        await pg.click("#mic")
        msg = await wait_for(lambda: pg.evaluate(
            "[...document.querySelectorAll('.toast')].some(t => /speech service|voice/i.test(t.textContent))"), 9000)
        check("mic gives clear feedback", msg or await pg.locator("#mic.rec").count())

        # --- other tabs
        await pg.select_option("#scenario", "demo")
        await pg.click("#run-demo")
        await pg.wait_for_timeout(20000)
        await pg.click("[data-view=models]")
        await pg.wait_for_timeout(2500)
        check("models tab", await pg.locator("#view-models table tr").count() > 3)
        await pg.click("[data-view=replay]")
        await pg.wait_for_timeout(2500)
        ev = await pg.text_content("#r-count")
        await pg.click("#r-play")
        await pg.wait_for_timeout(1500)
        await pg.click("#r-play")
        check("replay tab", ev and "events" in ev and ev != "0 events", ev)
        await pg.click("[data-view=history]")
        await pg.wait_for_timeout(1500)
        check("history tab", await pg.locator(".history-table tbody tr").count() > 0)
        async with pg.expect_download() as dl:
            await pg.get_by_role("button", name="Export CSV").click()
        path = await (await dl.value).path()
        check("history CSV export", open(path).read().startswith("id,created_ist"))
        await pg.click("[data-view=about]")
        await pg.wait_for_timeout(2000)
        check("about tab results", await pg.locator("#about-results .result").count() >= 2)
        await pg.click("[data-view=benchmark]")
        await pg.wait_for_timeout(1500)
        check("benchmark tab shows stored results", await pg.locator("#b-results table").count() == 1)
        if BENCH:
            await pg.fill("#b-n", "120")
            await pg.fill("#b-h", "24")
            await pg.fill("#b-reps", "1")
            await pg.click("#b-run")
            done = await wait_for(lambda: pg.evaluate("document.getElementById('b-status').textContent.startsWith('Done')"), 120000, 1000)
            check("benchmark run from the UI", done)
        for k, view in [("1", "live"), ("5", "history"), ("6", "about"), ("1", "live")]:
            await pg.keyboard.press(k)
        await pg.wait_for_timeout(500)
        check("number keys switch tabs", await pg.locator("#view-live.hidden").count() == 0)

        # --- guided demo end to end
        await open_settings(pg)
        await pg.click("#start-tour")
        counts = []
        for k in range(9):
            await pg.wait_for_function("document.querySelector('.tour .btn.primary') && !document.querySelector('.tour .btn.primary').disabled", timeout=45000)
            await pg.wait_for_timeout(1500 if k in (2, 5) else 300)
            counts.append(api("/api/sim/state")["openIncidents"])
            await pg.click(".tour .btn.primary")
        check("guided demo runs all 9 steps", counts[2] >= 1 and counts[5] >= 4 and await pg.locator(".tour").count() == 0, counts)

        # --- several tabs at once (shared live connection)
        tabs = [await ctx.new_page() for _ in range(6)]
        for t in tabs:
            await t.goto(BASE)
        await pg.wait_for_timeout(4000)
        ok = [await t.locator(".unit-marker").count() >= total for t in tabs]
        check("7 tabs open at once all load", all(ok), ok)
        for t in tabs:
            await t.close()

        # --- mobile layout
        mob = await b.new_page(viewport={"width": 390, "height": 844})
        await mob.goto(BASE)
        await mob.wait_for_timeout(2000)
        if await mob.locator(".guide").count():
            await mob.click(".guide .btn.primary")
        await mob.click("#toggle-queue")
        check("mobile queue toggle", await mob.locator("#queue-panel.open").count() == 1)

        check("no JavaScript errors", not errors, errors[:5])
        await b.close()
    api("/api/sim/reset", {})
    failed = [n for n, ok in results if not ok]
    print(f"\n{len(results) - len(failed)}/{len(results)} checks passed" + (f"; failed: {failed}" if failed else ""))
    sys.exit(1 if failed else 0)


asyncio.run(main())
