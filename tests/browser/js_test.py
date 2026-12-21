import asyncio, json, sys
from playwright.async_api import async_playwright
quote = json.load(open("/tmp/q.json")); ins = open("/tmp/ins.js").read(); scr = open("/tmp/scr.js").read()
HTML = """<body style='margin:0'>
<input id=i value='abc'><textarea id=t></textarea><div id=ce contenteditable style='border:1px solid'>x</div>
<div id=inner style='position:absolute;left:300px;top:100px;width:300px;height:200px;overflow:auto'><div style='height:2000px'>dentro</div></div>
<div style='height:4000px'></div></body>"""
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch(); pg = await b.new_page(viewport={"width":1000,"height":600})
        await pg.set_content(HTML)
        # quote: round trip
        for i, s in enumerate(["ciao", 'a"b\'c\\d\nfine </script> \u2028', "caff\u00e8 \U0001F600"]):
            got = await pg.evaluate(f"({json.dumps(quote[i])})") if False else await pg.evaluate("(" + json.dumps(quote[i]) + ")")
            print("quote", i, got == s)
        # insertText: input (cursore a meta), textarea, contenteditable
        await pg.focus("#i"); await pg.evaluate("document.getElementById('i').setSelectionRange(1,1)")
        await pg.evaluate(ins); print("input:", await pg.input_value("#i"))
        await pg.focus("#t"); await pg.evaluate(ins); await pg.evaluate(ins); print("textarea:", await pg.input_value("#t"))
        await pg.focus("#ce"); await pg.evaluate(ins); print("contenteditable:", await pg.inner_text("#ce"))
        # evento input scatta (React-like)
        await pg.evaluate("window.n=0;document.getElementById('i').addEventListener('input',()=>window.n++)")
        await pg.focus("#i"); await pg.evaluate(ins); print("evento input:", await pg.evaluate("window.n"))
        # scroll: puntatore a (300,200) su vista di 1000 px = zona del riquadro interno (left300 top100 .. 600x300)
        await pg.evaluate(scr); await pg.wait_for_timeout(100)
        print("riquadro scrollTop:", await pg.evaluate("document.getElementById('inner').scrollTop"), "pagina:", await pg.evaluate("scrollY"))
        # fuori dal riquadro -> pagina
        await pg.evaluate(scr.replace("(300.0,200.0", "(50.0,500.0")); await pg.wait_for_timeout(100)
        print("dopo fuori: pagina scrollY:", await pg.evaluate("scrollY"))
        await b.close()
asyncio.run(main())
