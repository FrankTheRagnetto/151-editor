#!/usr/bin/env python3
"""Disegno su carta → copia digitale fedele (#r2zh). Niente ridisegnato, niente pulito: solo la luce e il giallo tolti.

    python3 disegno.py FOTO [FOTO…] [--uscita CARTELLA]

Per ogni foto, accanto (o in --uscita), tre PNG a piena risoluzione:
    <nome> - bw.png       carta bianca piena, inchiostro nero pieno, matita come grigio (per colorare)
    <nome> - grey.png     tutti i toni della foto, senza la luce della lampada né il giallo
    <nome> - sticker.png  linee nere su trasparente: l'inchiostro pieno, la matita mezza trasparente, la carta via
Il foglio si raddrizza e si ritaglia solo se i suoi quattro bordi si vedono tutti; altrimenti l'inquadratura resta com'è.
Ogni passo è una curva sui toni, uguale per ogni pixel (più scuro nella foto = più scuro nella copia): nulla si inventa.
Esce 0 se tutte le foto sono fatte; 1 se una non si legge; 3 se manca una libreria (lo dice).
"""
import os
import sys

try:
    import numpy as np
    from PIL import Image, ImageFilter, ImageOps
except ImportError as e:  # mai muto: chi lo lancia legge cosa manca
    print(f"disegno: the {e.name} library is missing on this PC (pacman -S python-numpy python-pillow)", file=sys.stderr)
    sys.exit(3)

Image.MAX_IMAGE_PIXELS = 200_000_000   # uno scanner a 1200 dpi fa fogli grandi: non è una bomba
LUMA = np.array([0.299, 0.587, 0.114], np.float32)
USCITE = ("bw", "grey", "sticker")


def apri(percorso):
    im = Image.open(percorso)
    return ImageOps.exif_transpose(im).convert("RGB")   # il telefono salva di lato e scrive come girarla


def _allaga(semi, via):
    """Riempimento dai [semi] attraverso [via] (maschere booleane), a passi di 4 vicini."""
    fatto = semi & via
    while True:
        n = fatto.copy()
        n[1:] |= fatto[:-1]; n[:-1] |= fatto[1:]; n[:, 1:] |= fatto[:, :-1]; n[:, :-1] |= fatto[:, 1:]
        n &= via
        if (n == fatto).all():
            return fatto
        fatto = n


def foglio(im):
    """I 4 angoli del foglio (alto-sx, alto-dx, basso-dx, basso-sx, in px della foto) se si vede tutto; None = lascia così."""
    f = max(1, round(max(im.size) / 1000))   # ~1000 px di lato: angoli a pochi pixel veri, abbastanza svelto
    L = np.asarray(im.reduce(f).convert("L").filter(ImageFilter.MedianFilter(5)), np.float32)
    h, w = L.shape
    # soglia di Otsu: carta chiara contro il tavolo
    isto, _ = np.histogram(L, 256, (0, 256)); p = isto / isto.sum(); i = np.arange(256)
    w0 = np.cumsum(p); m = np.cumsum(p * i); mt = m[-1]
    with np.errstate(divide="ignore", invalid="ignore"):
        s = (mt * w0 - m) ** 2 / (w0 * (1 - w0))
    t = int(np.nanargmax(s))
    scuro = L <= t
    bordo = np.zeros_like(scuro); bordo[0] = bordo[-1] = True; bordo[:, 0] = bordo[:, -1] = True
    fuori = _allaga(bordo, scuro)          # il tavolo: lo scuro che tocca il bordo della foto
    if fuori.mean() < 0.03:
        return None                        # il foglio riempie la foto: niente da ritagliare
    carta = ~fuori
    ys, xs = np.nonzero(carta)
    if carta.mean() < 0.2:
        return None
    angoli = [np.argmin(xs + ys), np.argmax(xs - ys), np.argmax(xs + ys), np.argmin(xs - ys)]
    q = np.array([[xs[k], ys[k]] for k in angoli], np.float64)
    # il foglio deve essere un quadrilatero pieno e non toccare il bordo: altrimenti non è tutto in foto
    x, y = q[:, 0], q[:, 1]
    area = 0.5 * abs(np.dot(x, np.roll(y, 1)) - np.dot(y, np.roll(x, 1)))
    if area < 0.9 * carta.sum() or area > 1.1 * carta.sum():
        return None
    if (x <= 0).any() or (y <= 0).any() or (x >= w - 1).any() or (y >= h - 1).any():
        return None
    return (q + 0.5) * f


def raddrizza(im, q):
    """Il foglio dai suoi 4 angoli a un rettangolo, alla sua risoluzione vera (lati più lunghi), un filo dentro i bordi."""
    lato = lambda a, b: float(np.hypot(*(q[a] - q[b])))
    W = int(round(max(lato(0, 1), lato(3, 2)))); H = int(round(max(lato(0, 3), lato(1, 2))))
    dst = np.array([[0, 0], [W, 0], [W, H], [0, H]], np.float64)
    A = []; B = []
    for (X, Y), (u, v) in zip(dst, q):    # trasformazione dal rettangolo alla foto (come la vuole PIL)
        A += [[X, Y, 1, 0, 0, 0, -u * X, -u * Y], [0, 0, 0, X, Y, 1, -v * X, -v * Y]]; B += [u, v]
    c = np.linalg.solve(np.array(A), np.array(B))
    out = im.transform((W, H), Image.PERSPECTIVE, tuple(c), Image.BICUBIC)
    m = max(2, int(0.006 * min(W, H)))     # il bordo del foglio e l'ombra del tavolo restano fuori
    return out.crop((m, m, W - m, H - m))


def sfondo(im, grado=4):
    """La luce sulla carta: una superficie liscia (polinomio di grado 4 in x, y, per ogni colore) adattata ai soli pixel
    di carta: si adatta, si tolgono i pixel più scuri di lei (linee, matita, ombre di disegno, di qualunque grandezza),
    si riadatta. Una lampada è liscia, un disegno no: così nessuna zona di matita grande viene presa per luce, e i bordi
    più bui della foto non si ingrigiscono (prima: filtro del massimo, mangiava la matita larga e ingrigiva i lati)."""
    s = np.asarray(im.reduce(8), np.float32)
    h, w, _ = s.shape
    y, x = np.mgrid[0:h, 0:w]
    x = (x.ravel() / max(w - 1, 1)) * 2 - 1; y = (y.ravel() / max(h - 1, 1)) * 2 - 1
    M = np.stack([x ** i * y ** j for i in range(grado + 1) for j in range(grado + 1 - i)], 1)
    v = s.reshape(-1, 3)
    tieni = v.sum(1) > np.percentile(v.sum(1), 30)        # primo giro: il 70% più chiaro
    for _ in range(6):
        k, *_ = np.linalg.lstsq(M[tieni], v[tieni], rcond=None)
        res = (v - M @ k).sum(1)
        sd = 1.4826 * np.median(np.abs(res[tieni]))
        tieni = res > -2.0 * sd                             # più scuro della luce = disegno: fuori
    H, W = im.size[1], im.size[0]
    yy = np.linspace(-1, 1, H, dtype=np.float32)[:, None]; xx = np.linspace(-1, 1, W, dtype=np.float32)[None, :]
    out = np.zeros((H, W, 3), np.float32)
    for n, (i, j) in enumerate((i, j) for i in range(grado + 1) for j in range(grado + 1 - i)):
        out += (xx ** i * yy ** j)[..., None] * k[n]
    return out


def toni(im):
    """Quanto è chiaro ogni pixel rispetto alla carta sotto la stessa luce (1 = carta), senza il colore della luce."""
    a = np.asarray(im, np.float32)
    r = a / np.maximum(sfondo(im), 1.0)
    return np.clip(r, 0, 1.5) @ LUMA


def livelli(lum):
    """Carta (la sua mediana e la sua grana) e inchiostro (i pixel più scuri), misurati sulla foto stessa."""
    carta = lum[lum > 0.75]
    c = float(np.median(carta)) if carta.size else 1.0
    g = float(np.median(np.abs(carta - c))) * 1.4826 if carta.size else 0.02   # grana: deviazione robusta
    nero = float(np.percentile(lum, 0.5))
    return c, g, nero


def converti(lum):
    c, g, nero = livelli(lum)
    def curva(l, bianco, nero_, gamma):
        x = np.clip((l - nero_) / max(bianco - nero_, 1e-3), 0, 1)
        return (x ** gamma * 255 + 0.5).astype(np.uint8)
    grey = curva(lum, c + 2 * g, nero, 1.0)          # la carta appena sopra la sua grana: i toni restano quelli
    # b/n: il rumore del telefono (meno di un pixel) via prima della soglia, se no la matita chiara si sbriciola in puntini;
    # poi la carta bianca piena, l'inchiostro nero pieno, la matita più presente (misure del 20/12 nel registro, #r2zh)
    u8 = Image.fromarray((np.clip(lum, 0, 1) * 255 + 0.5).astype(np.uint8)).filter(ImageFilter.GaussianBlur(0.8))
    l2 = np.asarray(u8, np.float32) / 255
    bw = curva(l2, c - 1.5 * g, nero + 0.05, 1.6)
    sticker = np.zeros(lum.shape + (4,), np.uint8)
    sticker[..., 3] = 255 - bw                       # nero ovunque; quanto si vede = quanto è scuro
    return {"bw": Image.fromarray(bw, "L"), "grey": Image.fromarray(grey, "L"), "sticker": Image.fromarray(sticker, "RGBA")}


def nomi(foto, uscita):
    base = os.path.splitext(os.path.basename(foto))[0]
    d = uscita or os.path.dirname(os.path.abspath(foto))
    return {k: os.path.join(d, f"{base} - {k}.png") for k in USCITE}


def fai(foto, uscita=None):
    im = apri(foto)
    q = foglio(im)
    if q is not None:
        im = raddrizza(im, q)
    out = converti(toni(im))
    for k, dest in nomi(foto, uscita).items():
        part = f"{dest}.{os.getpid()}.part"
        out[k].save(part, "PNG")
        os.replace(part, dest)               # un troncato non prende mai il nome buono
    return im.size, q is not None


def main(argv):
    uscita = None
    if "--uscita" in argv:
        i = argv.index("--uscita"); uscita = argv[i + 1]; del argv[i:i + 2]
        os.makedirs(uscita, exist_ok=True)
    if not argv:
        print(__doc__, file=sys.stderr); return 2
    rotte = 0
    for f in argv:
        try:
            (w, h), rad = fai(f, uscita)
            print(f"disegno: {os.path.basename(f)} → {w}×{h}{' (foglio raddrizzato)' if rad else ''}")
        except Exception as e:                # una foto rotta non ferma le altre
            print(f"disegno: {os.path.basename(f)} could not be read: {e}", file=sys.stderr); rotte += 1  # finisce nel «not converted.txt» dell'utente
    return 1 if rotte else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
