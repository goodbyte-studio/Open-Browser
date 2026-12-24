from html.parser import HTMLParser
from pathlib import Path
import json, re, struct, xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
class Page(HTMLParser):
    def __init__(self):
        super().__init__(); self.ids=set(); self.refs=[]; self.meta={}; self.canonical=None; self.h1=0; self.ld=False; self.ld_data=""; self.titles=0
    def handle_starttag(self,tag,attrs):
        a=dict(attrs)
        if "id" in a:
            assert a["id"] not in self.ids
            self.ids.add(a["id"])
        if tag=="h1": self.h1+=1
        if tag=="title": self.titles+=1
        if tag=="meta": self.meta[a.get("name",a.get("property",""))]=a.get("content","")
        if tag=="link" and a.get("rel")=="canonical": self.canonical=a.get("href")
        if tag in ("a","img","link"):
            ref=a.get("href",a.get("src"))
            if ref: self.refs.append(ref)
        if tag=="script" and a.get("type")=="application/ld+json": self.ld=True
    def handle_data(self,data):
        if self.ld:self.ld_data+=data
    def handle_endtag(self,tag):
        if tag=="script":self.ld=False

p=Page()
markup=(DOCS/"index.html").read_text()
p.feed(markup)
assert p.h1==1 and p.titles==1
assert len(p.meta["description"])>90 and p.meta["robots"]=="index, follow"
assert p.canonical.startswith("https://goodbyte-studio.github.io/") and p.canonical.endswith("/")
assert p.meta["og:url"]==p.canonical and p.meta["og:image"]==p.canonical+"assets/social.png"
ld=json.loads(p.ld_data)
assert ld["@type"]=="SoftwareApplication" and ld["url"]==p.canonical
for link in p.refs:
    if link.startswith("#"): assert link[1:] in p.ids,link
    elif "://" not in link: assert (DOCS/link).exists(),link
for name,size in (("icon.png",(192,192)),("social.png",(1200,630))):
    payload=(DOCS/"assets"/name).read_bytes()
    assert payload[:8]==b"\x89PNG\r\n\x1a\n"
    assert struct.unpack(">II",payload[16:24])==size
    assert len(payload)<200_000
ns={"s":"http://www.sitemaps.org/schemas/sitemap/0.9"}
assert ET.parse(DOCS/"sitemap.xml").find("s:url/s:loc",ns).text==p.canonical
assert "noindex" in (DOCS/"404.html").read_text()
assert (DOCS/".nojekyll").exists()
def luminance(hexstr):
    rgb=[int(hexstr[i:i+2],16)/255 for i in (1,3,5)]
    return sum(w*(v/12.92 if v<=.04045 else ((v+.055)/1.055)**2.4) for v,w in zip(rgb,(.2126,.7152,.0722)))
colors=dict(re.findall(r"--(bg|panel|ink|muted|accent|btntext):(#[0-9a-fA-F]{6})",markup))
for a,b in (("ink","bg"),("ink","panel"),("muted","bg"),("muted","panel"),("accent","bg"),("accent","panel"),("btntext","accent")):
    x,y=sorted([luminance(colors[a]),luminance(colors[b])]); ratio=(y+.05)/(x+.05)
    assert ratio>=4.5,(a,b,ratio)
print("Metadata, sitemap, internal anchors and assets, icon/social PNGs, WCAG AA text contrast passed.")
