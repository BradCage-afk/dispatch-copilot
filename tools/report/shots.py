import asyncio, json, urllib.request
from playwright.async_api import async_playwright
B = "http://localhost:8085"; F = "/tmp/claude-1002/report/fig/"
def api(path, body=None):
    req = urllib.request.Request(B + path, data=None if body is None else json.dumps(body).encode(), headers={"content-type": "application/json"}, method="POST" if body is not None else "GET")
    return json.load(urllib.request.urlopen(req))
async def main():
    api("/api/sim/reset", {}); api("/api/sim/speed", {"speed": 20})
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(viewport={"width": 1440, "height": 860}, device_scale_factor=1.5)
        await ctx.add_init_script("localStorage.setItem('dispatch.prefs.v1', JSON.stringify({onboardingSeen:true}))")
        pg = await ctx.new_page()
        await pg.goto(B); await pg.wait_for_timeout(1500)
        await pg.screenshot(path=F + "s_guide_none.png")
        api("/api/scenarios/demo/run", {}); await pg.wait_for_timeout(30000)
        await pg.screenshot(path=F + "s_live.png")
        await pg.locator("#queue .card").first.click(); await pg.wait_for_timeout(1500)
        await pg.screenshot(path=F + "s_detail.png", clip={"x": 1080, "y": 96, "width": 360, "height": 660})
        await pg.screenshot(path=F + "s_live_selected.png")
        await pg.keyboard.press("Escape")
        await pg.click("#fab-report"); await pg.locator(".qr-type", has_text="ACCIDENT").click()
        await pg.fill(".qr input[type=search]", "Hebbal"); await pg.wait_for_timeout(300)
        await pg.locator(".qr-results button").first.click(); await pg.locator(".qr-chip", has_text="Bleeding").click()
        await pg.wait_for_timeout(500); await pg.screenshot(path=F + "s_quick.png")
        await pg.keyboard.press("Escape")
        await pg.fill("#msg", "bhai silk board ke paas aag lagi hai, building mein log phase hai"); await pg.dispatch_event("#msg", "input")
        await pg.wait_for_timeout(2000); await pg.screenshot(path=F + "s_preview.png"); await pg.fill("#msg", ""); await pg.dispatch_event("#msg", "input")
        api("/api/sim/reset", {}); await pg.wait_for_timeout(1500)
        await pg.select_option("#scenario", "monsoon"); await pg.click("#run-demo"); await pg.wait_for_timeout(32000)
        await pg.click("#fit-all"); await pg.wait_for_timeout(1500)
        await pg.screenshot(path=F + "s_surge.png")
        await pg.click("#toggle-heat"); await pg.wait_for_timeout(2500); await pg.screenshot(path=F + "s_heat.png"); await pg.click("#toggle-heat")
        for tab in ["benchmark", "models", "replay", "history", "about"]:
            await pg.click(f"[data-view={tab}]"); await pg.wait_for_timeout(3000)
            if tab == "benchmark":
                await pg.evaluate("document.getElementById('b-results').scrollIntoView()"); await pg.wait_for_timeout(800)
            if tab == "replay":
                await pg.evaluate("() => { const r = document.getElementById('r-pos'); r.value = 700; r.dispatchEvent(new Event('input')); }"); await pg.wait_for_timeout(1000)
            await pg.screenshot(path=F + f"s_{tab}.png")
            if tab == "about":
                await pg.evaluate("document.getElementById('about-results').scrollIntoView({block:'center'})"); await pg.wait_for_timeout(800)
                await pg.screenshot(path=F + "s_about_results.png")
        await pg.click("[data-view=live]"); await pg.click("#help"); await pg.wait_for_timeout(800); await pg.screenshot(path=F + "s_guide.png")
        await pg.keyboard.press("Escape")
        await pg.click("#settings-btn"); await pg.click("#start-tour")
        for k in range(3):
            await pg.wait_for_function("!document.querySelector('.tour .btn.primary').disabled", timeout=40000); await pg.wait_for_timeout(1200)
            if k < 2: await pg.click(".tour .btn.primary")
        await pg.wait_for_timeout(1500); await pg.screenshot(path=F + "s_tour.png")
        await pg.click(".tour .btn", has_text="Exit") if False else await pg.locator(".tour .btn", has_text="Exit").click()
        mob = await b.new_page(viewport={"width": 390, "height": 844}, device_scale_factor=2)
        await mob.add_init_script("localStorage.setItem('dispatch.prefs.v1', JSON.stringify({onboardingSeen:true}))")
        await mob.goto(B); await mob.wait_for_timeout(2500); await mob.screenshot(path=F + "s_mobile.png")
        await b.close()
    api("/api/sim/reset", {})
asyncio.run(main())
