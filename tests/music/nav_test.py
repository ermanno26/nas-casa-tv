import sys, asyncio
from playwright.async_api import async_playwright
JS = open(sys.argv[1]).read()
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        pg = await b.new_page(viewport={"width":1280,"height":720})
        await pg.goto("file://" + sys.argv[2]); await pg.add_script_tag(content=JS)
        act = lambda: pg.evaluate("document.activeElement.id||document.activeElement.textContent.trim()")
        seq = []
        for k in ["ArrowRight","ArrowRight","ArrowRight","ArrowRight","ArrowDown","ArrowRight","ArrowLeft","ArrowUp","ArrowLeft","ArrowLeft"]:
            await pg.keyboard.press(k); seq.append((k, await act()))
        for s in seq: print(s)
        # Enter su un div role=button
        await pg.keyboard.press("ArrowRight"); await pg.keyboard.press("ArrowRight")
        for _ in range(8):
            if await act() in ("r1a",): break
            await pg.keyboard.press("ArrowUp"); await pg.keyboard.press("ArrowRight")
        await pg.keyboard.press("Enter"); print("clicked:", await pg.evaluate("window.clicked"))
        # scorrimento verso il basso fino a "fine"
        for _ in range(12): await pg.keyboard.press("ArrowDown")
        print("dopo molte frecce giu:", await act())
        print("media:", await pg.evaluate("window.__tvMedia('toggle')"))
        await b.close()
asyncio.run(main())
