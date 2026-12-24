from pathlib import Path
from playwright.sync_api import sync_playwright
root=Path(__file__).resolve().parents[1]
d=root/"docs"
out=root/"site-evidence"
out.mkdir(exist_ok=True)
with sync_playwright() as p:
    b=p.chromium.launch(channel="chrome",headless=True)
    for width,height in [(390,844),(768,900),(1440,1000)]:
        page=b.new_page(viewport={"width":width,"height":height},device_scale_factor=1)
        errors=[]
        page.on("pageerror",lambda e:errors.append(str(e)))
        page.goto((d/"index.html").as_uri())
        page.wait_for_load_state("networkidle")
        assert page.locator("h1").count()==1
        assert page.evaluate("document.documentElement.scrollWidth<=innerWidth"), width
        assert page.locator("img").evaluate_all("(imgs)=>imgs.every(i=>i.complete&&i.naturalWidth>0)")
        for a in page.locator('a[href^="#"]').all(): assert page.locator(a.get_attribute("href")).count()==1
        page.locator("details summary").first.click()
        assert page.locator("details[open]").count()==1
        assert not errors,errors
        page.screenshot(path=str(out/f"site-{width}.png"),full_page=True)
        page.close()
        print(f"Responsive layout, FAQ toggle, media and anchor navigation passed: {width}px")
    b.close()
