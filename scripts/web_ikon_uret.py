#!/usr/bin/env python3
"""FM Mesai web: ikon üreteci (bir kez çalıştırılır, çıktılar depoya girer).

Kullanım:  python scripts/web_ikon_uret.py "F:/SAP Kontrol/fm-tasarim-v3"

- <tasarim>/ikonlar/*.svg  ->  web/js/ikonlar.js  (satır içi SVG metinleri; yalnız statik içerik)
- Başlatıcı A (kronometre + şimşek, lacivert zemin) -> web/ikon/*.png (PWA + iOS ana ekran)
Tasarım kaynağı: fm-tasarim-v3/TASARIM-V3.md (Yön B, başlatıcı A, M7 beyaz yazı).
"""
import json
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw

KOK = Path(__file__).resolve().parent.parent
WEB = KOK / "web"


def ikonlar_js(tasarim: Path) -> None:
    kaynak = tasarim / "ikonlar"
    ikonlar = {}
    for f in sorted(kaynak.glob("*.svg")):
        ad = f.stem
        if ad.startswith("hat-"):
            continue
        s = f.read_text(encoding="utf-8")
        ic = re.search(r"<svg[^>]*>(.*)</svg>", s, re.S).group(1)
        ic = re.sub(r"<title>.*?</title>", "", ic, flags=re.S)
        ikonlar[ad] = ic
    hat = {}
    for ad in ("M2", "M7"):
        s = (kaynak / f"hat-{ad}.svg").read_text(encoding="utf-8")
        s = re.sub(r"<title>.*?</title>", "", s, flags=re.S)
        s = s.replace('width="48" height="48" ', "")
        hat[ad] = s
    cikti = (
        "// Otomatik üretildi: scripts/web_ikon_uret.py (fm-tasarim-v3/ikonlar). Elle düzenlemeyin.\n"
        "export const IKONLAR = " + json.dumps(ikonlar, ensure_ascii=False, indent=1) + ";\n"
        "export const HAT_ROZETLERI = " + json.dumps(hat, ensure_ascii=False, indent=1) + ";\n"
    )
    (WEB / "js").mkdir(parents=True, exist_ok=True)
    (WEB / "js" / "ikonlar.js").write_text(cikti, encoding="utf-8")
    print("ikonlar.js:", len(ikonlar), "ikon")


def baslatici_png(boyut: int) -> Image.Image:
    """baslatici-A.svg geometrisinin (108x108) PIL ile çizimi; 4x süper örnekleme."""
    ss = 4
    n = boyut * ss
    k = n / 108.0
    im = Image.new("RGB", (n, n), "#0A3D6E")
    d = ImageDraw.Draw(im)

    def t(x, y):  # (54,54) çevresinde 1,15 ölçek
        return ((54 + (x - 54) * 1.15) * k, (54 + (y - 54) * 1.15) * k)

    def w(v):
        return v * 1.15 * k

    # halka
    cx, cy = t(54, 55)
    r = 21 * 1.15 * k
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline="#FFFFFF", width=int(w(5.5)))
    # kapak
    x0, y0 = t(49, 25.5)
    x1, y1 = t(59, 31)
    d.rounded_rectangle([x0, y0, x1, y1], radius=w(1.5), fill="#FFFFFF")
    # kol
    a, b = t(70.5, 34.5), t(74, 31)
    d.line([a, b], fill="#FFFFFF", width=int(w(5)))
    for p in (a, b):
        rr = w(2.5)
        d.ellipse([p[0] - rr, p[1] - rr, p[0] + rr, p[1] + rr], fill="#FFFFFF")
    # şimşek
    pts = [(57, 38), (46, 56.5), (53.5, 56.5), (51, 71), (62.5, 51.5), (55, 51.5)]
    d.polygon([t(x, y) for x, y in pts], fill="#F2B705")
    return im.resize((boyut, boyut), Image.LANCZOS)


def pngler() -> None:
    (WEB / "ikon").mkdir(parents=True, exist_ok=True)
    for ad, b in (("ikon-192.png", 192), ("ikon-512.png", 512), ("apple-touch-icon.png", 180), ("favicon-64.png", 64)):
        baslatici_png(b).save(WEB / "ikon" / ad, optimize=True)
        print(ad)


if __name__ == "__main__":
    tasarim = Path(sys.argv[1] if len(sys.argv) > 1 else "F:/SAP Kontrol/fm-tasarim-v3")
    ikonlar_js(tasarim)
    pngler()
