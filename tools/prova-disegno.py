#!/usr/bin/env python3
"""Prova di disegno.py (#r2zh) su fogli finti fatti qui (mai disegni veri): esce non-zero se una cosa si rompe.
1. luce storta e gialla: inchiostro nero pieno, matita chiara TENUTA, carta bianca, piena risoluzione, nulla inventato
2. foglio storto su un tavolo scuro: trovato, raddrizzato, ritagliato alla sua misura
3. foglio che riempie la foto: la foto resta intera, stessi pixel"""
import os, sys, tempfile
sys.dont_write_bytecode = True   # niente __pycache__ dentro le risorse del PC
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "pc", "src", "main", "resources"))
import numpy as np
from PIL import Image, ImageDraw
import disegno as d

rotte = []
def ok(cond, cosa):
    print(("ok   " if cond else "ROSSO ") + cosa)
    if not cond: rotte.append(cosa)

def foglio_finto(W=1200, H=1600):
    """Carta con un tratto d'inchiostro, una macchia di matita chiara e una riga di matita sottile."""
    f = Image.new("L", (W, H), 245); g = ImageDraw.Draw(f)
    g.rectangle((200, 300, 1000, 330), fill=20)               # inchiostro, 30 px
    g.rectangle((200, 600, 600, 900), fill=200)                # matita chiara (18% più scura della carta)
    g.line((200, 1100, 1000, 1150), fill=215, width=4)         # una riga di matita sottile
    g.rectangle((700, 600, 1000, 900), fill=245)               # carta vuota
    return f

def luce(f, seme=1):
    """La lampada: più chiaro al centro, giallo, un po' di grana del telefono."""
    a = np.asarray(f, np.float32) / 255
    H, W = a.shape
    yy, xx = np.mgrid[0:H, 0:W]
    lampada = 1.0 - 0.35 * (((xx - W * 0.4) / W) ** 2 + ((yy - H * 0.3) / H) ** 2)
    rgb = np.stack([a * lampada * k for k in (1.0, 0.9, 0.78)], -1)
    rgb += np.random.default_rng(seme).normal(0, 0.012, rgb.shape)
    return Image.fromarray((np.clip(rgb, 0, 1) * 255).astype(np.uint8), "RGB")

with tempfile.TemporaryDirectory() as t:
    # 1
    p = os.path.join(t, "storta.jpg"); luce(foglio_finto()).save(p, quality=92)
    d.fai(p)
    n = d.nomi(p, None)
    bw = np.asarray(Image.open(n["bw"])); gr = np.asarray(Image.open(n["grey"])); st = np.asarray(Image.open(n["sticker"]))
    ok(bw.shape == (1600, 1200) and gr.shape == (1600, 1200) and st.shape == (1600, 1200, 4), f"piena risoluzione: 1200×1600 → {bw.shape[1]}×{bw.shape[0]}")
    ok(np.median(bw[305:325, 220:980]) < 30, f"inchiostro nero pieno nel b/n: {np.median(bw[305:325, 220:980]):.0f}")
    m = np.median(bw[620:880, 220:580]); ok(60 < m < 235, f"macchia di matita tenuta nel b/n come grigio (60–235): {m:.0f}")
    r = np.median(bw[1110:1135, 400:800].min(0)); ok(r < 235, f"riga di matita sottile tenuta nel b/n (<235): {r:.0f}")
    c = (bw[620:880, 720:980] >= 250).mean(); ok(c > 0.98, f"carta bianca nel b/n nonostante luce e giallo: {c:.1%}")
    ok(np.median(gr[620:880, 220:580]) < np.median(gr[620:880, 720:980]) - 20, "grigio: la matita più scura della carta")
    ok(st[..., :3].max() == 0 and st[305:325, 220:980, 3].min() > 200 and st[620:880, 720:980, 3].mean() < 5 and 20 < np.median(st[620:880, 220:580, 3]) < 200,
       "sticker: inchiostro pieno, matita a metà, carta trasparente")
    # nulla inventato: dove il foglio vero è uguale, la copia è uguale (sinistra e destra della carta vuota, luce diversa)
    ok(abs(float(gr[100:250, 100:300].mean()) - float(gr[1300:1500, 900:1100].mean())) < 12, "luce tolta: due angoli di carta uguali nel grigio")
    # 2
    tav = Image.new("RGB", (1800, 2200), (60, 45, 35))
    f = luce(foglio_finto()).rotate(7, expand=True, fillcolor=(60, 45, 35), resample=Image.BICUBIC)
    tav.paste(f, (150, 150))
    p2 = os.path.join(t, "tavolo.jpg"); tav.save(p2, quality=92)
    (w, h), rad = d.fai(p2)
    ok(rad, "foglio sul tavolo trovato")
    ok(abs(w - 1200) < 1200 * 0.04 and abs(h - 1600) < 1600 * 0.04, f"ritagliato alla misura del foglio (1200×1600 ±4%): {w}×{h}")
    b2 = np.asarray(Image.open(d.nomi(p2, None)["bw"]))
    righe = np.nonzero((b2[:, int(w * 0.3):int(w * 0.7)] < 80).mean(1) > 0.9)[0]
    ok(righe.size > 0 and righe.max() - righe.min() < 50, f"raddrizzato: il tratto d'inchiostro è orizzontale (righe nere piene: {righe.size})")
    ok((b2[:15, :] >= 250).mean() > 0.95 and (b2[-15:, :] >= 250).mean() > 0.95, "niente tavolo nei bordi della copia")
    # 3
    (w3, h3), rad3 = d.fai(p)
    ok(not rad3 and (w3, h3) == (1200, 1600), "foglio che riempie la foto: inquadratura intera")
    # 4 una foto rotta non ferma le altre e lo dice
    rp = os.path.join(t, "rotta.jpg"); open(rp, "wb").write(b"no")
    ok(d.main([rp, p]) == 1 and os.path.isfile(d.nomi(p, None)["bw"]), "foto rotta: uscita 1, le altre fatte")

print(f"disegno: {len(rotte)} rosse" if rotte else "disegno: tutto verde")
sys.exit(1 if rotte else 0)
