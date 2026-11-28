#!/usr/bin/env python3
"""Headless screenshot helper for UI checks: python3 tools/shot.py URL OUT.png [wait_ms] [js_to_run_first]"""
import sys, asyncio
from playwright.async_api import async_playwright

async def main():
    url, out = sys.argv[1], sys.argv[2]
    wait = int(sys.argv[3]) if len(sys.argv) > 3 else 3000
    script = sys.argv[4] if len(sys.argv) > 4 else None
    async with async_playwright() as p:
        b = await p.chromium.launch()
        pg = await b.new_page(viewport={"width": 1440, "height": 900})
        errors = []
        pg.on("console", lambda m: errors.append(f"{m.type}: {m.text}") if m.type in ("error", "warning") else None)
        pg.on("pageerror", lambda e: errors.append(f"pageerror: {e}"))
        await pg.goto(url)
        await pg.wait_for_timeout(1500)
        if script:
            await pg.evaluate(script)
        await pg.wait_for_timeout(wait)
        await pg.screenshot(path=out)
        for e in errors: print(e)
        await b.close()

asyncio.run(main())
