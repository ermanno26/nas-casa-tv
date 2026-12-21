import subprocess, sys, time, asyncio, json, os
from playwright.async_api import async_playwright
ROOT = "/home/claude/nas-tv"
out = "/tmp/rs"; os.makedirs(out, exist_ok=True)
subprocess.check_call(["javac", "-d", out, f"{ROOT}/browser/src/main/java/it/nascasa/browser/RemoteServer.java", f"{ROOT}/tests/browser/ServerMain.java"], stderr=subprocess.DEVNULL)
srv = subprocess.Popen(["java", "-cp", out, "it.nascasa.browser.ServerMain", f"{ROOT}/browser/src/main/assets/remote.html", "18765"], stdout=subprocess.PIPE, text=True)
assert srv.stdout.readline().startswith("READY")
import threading, queue
Q = queue.Queue()
threading.Thread(target=lambda: [Q.put(l.strip()) for l in srv.stdout], daemon=True).start()
def msgs():
    time.sleep(0.4); res = []
    while not Q.empty(): res.append(Q.get())
    return res
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(viewport={"width": 390, "height": 800}, has_touch=True, is_mobile=True)
        pg = await ctx.new_page()
        # senza codice: rifiutato
        r = await pg.goto("http://127.0.0.1:18765/"); print("senza codice:", r.status)
        r = await pg.goto("http://127.0.0.1:18765/?k=tok123"); print("con codice:", r.status)
        await pg.wait_for_timeout(600)
        print("URL mostrato:", await pg.input_value("#url"))
        print("pallino:", await pg.evaluate("document.getElementById('dot').className"))
        m = msgs(); print(m)
        # touchpad via CDP touch events
        cdp = await ctx.new_cdp_session(pg)
        async def touch(typ, pts): await cdp.send("Input.dispatchTouchEvent", {"type": typ, "touchPoints": pts})
        box = await pg.locator("#pad").bounding_box(); cx, cy = box["x"]+100, box["y"]+100
        await touch("touchStart", [{"x": cx, "y": cy, "id": 1}])
        for i in range(1, 6): await touch("touchMove", [{"x": cx+i*10, "y": cy+i*4, "id": 1}]); await pg.wait_for_timeout(20)
        await touch("touchEnd", [])
        await pg.wait_for_timeout(150)
        await touch("touchStart", [{"x": cx, "y": cy, "id": 1}]); await touch("touchEnd", [])
        await pg.wait_for_timeout(150)
        # due dita = scroll
        await touch("touchStart", [{"x": cx, "y": cy, "id": 1}, {"x": cx+40, "y": cy, "id": 2}])
        for i in range(1, 4): await touch("touchMove", [{"x": cx, "y": cy+i*15, "id": 1}, {"x": cx+40, "y": cy+i*15, "id": 2}]); await pg.wait_for_timeout(20)
        await touch("touchEnd", [])
        await pg.wait_for_timeout(200)
        print("\n".join(msgs()))
        # pulsanti
        await pg.click("button[data-p=p-keys]"); await pg.click("button[data-k=up]"); await pg.click("button[data-k=ok]")
        await pg.click("button[data-p=p-kb]"); await pg.fill("#kb", ""); await pg.type("#kb", "ciao"); await pg.keyboard.press("Backspace"); await pg.keyboard.press("Enter")
        await pg.click("button[data-p=p-vid]"); await pg.click("button[data-s='10']"); await pg.fill("#vurl", "http://x/y.mp4"); await pg.click("#vplay")
        await pg.fill("#url", "gatti simpatici"); await pg.click("#go")
        await pg.wait_for_timeout(300)
        print("\n".join(msgs()))
        await b.close()
asyncio.run(main()); srv.kill()
