#!/usr/bin/env python3
"""Le misure di #vw18 sull'A52s vero (S24 18/12: casa che scorre, anteprime sfocate, visore «tagliato a sinistra»).

  casa      contenuto della casa dentro lo schermo: ultimo pezzo dell'app contro l'inizio della barra dei gesti (px),
            e nessun nodo che scorre (scrollable=true)
  anteprime per ogni scheda chiesta: px disegnati nella scheda contro px dell'anteprima che il PC ha mandato;
            ingrandita = ROSSO, salvo pixel art a multiplo intero (pixel netti)
  visore    per ogni scheda chiesta: dove sta l'immagine sullo schermo; px tagliati per lato (devono essere 0)
            e px di sfondo per lato (>0 = il bordo si vede); forma uguale alla copia (±1%)
  bordi     casa, stanza e «Material»: ogni pezzo comincia allo stesso px da sinistra, lo stesso sui tre schermi (#n8h6);
            e la testa della stanza non si muove quando si apre la selezione

Uso: python3 tools/misura-schermi.py <seriale> [casa,anteprime,visore,bordi]   (foto in /tmp/misura-schermi-*.png; il seriale anche da TELEFONO=, con «-» al suo posto) · exit 1 se una misura è rossa.
Le schede le sceglie `schede()` dall'indice (le più nuove di ogni stanza). L'indice e le immagini del PC si leggono dalla tasca (porta.json).
"""
import io, json, os, re, subprocess, sys, time
from PIL import Image

ADB = os.path.expanduser("~/Android/Sdk/platform-tools/adb")
S = sys.argv[1] if len(sys.argv) > 1 and sys.argv[1] != "-" else os.environ.get("TELEFONO", "")
if not S: sys.exit("manca il telefono: python3 tools/misura-schermi.py <seriale adb> [pezzi] (o TELEFONO=<seriale>)")
PEZZI = sys.argv[2].split(",") if len(sys.argv) > 2 else ["casa", "anteprime", "visore", "bordi"]
PKG = "com.the151universe.art"
TASCA = json.load(open(os.path.expanduser("~/.config/151-editor/porta.json")))["tasca"]
INDICE = json.load(open(os.path.join(TASCA, "indice.json")))["voci"]


def schede(programma, est, quante=1, forme=False):
    """Le schede da misurare, prese dall'indice di chi usa l'app (mai nomi scritti qui: un progetto rinominato faceva rosso, #n8h6):
    le più nuove del programma con anteprima e copia [est], nome unico nella stanza e scrivibile da adb. [forme]: una larga e una alta, se ci sono."""
    V = [v for v in INDICE if v["programma"] == programma]
    quanti = {}
    for v in V: quanti[v["nome"]] = quanti.get(v["nome"], 0) + 1
    buone = sorted((v for v in V if v.get("anteprima") and (v.get("copia") or "").endswith(est) and quanti[v["nome"]] == 1
                    and re.fullmatch(r"[A-Za-z0-9]+( [A-Za-z0-9]+)*", v["nome"])), key=lambda v: -v["quando"])
    if forme:
        def larga(v):
            try: w, h = Image.open(os.path.join(TASCA, "copie", v["copia"])).size; return w >= h
            except Exception: return None
        prime = buone[:40]; L = [v for v in prime if larga(v) is True][:1]; A = [v for v in prime if larga(v) is False][:1]
        buone = L + A + [v for v in buone if v not in L + A]
    return [(programma, v["nome"]) for v in buone[:quante]]


ANTEPRIME = schede("Aseprite", ".gif") + schede("PhotoCraft", ".png") + schede("Blender", "")   # Blender: basta l'anteprima
VISORE = schede("PhotoCraft", ".png", 2, forme=True) + schede("Aseprite", ".gif")
SFONDO_VISORE = (0x1E, 0x1E, 0x1E)
SFONDO_SCHEDA = (0x30, 0x30, 0x30)   # R.color.riga: il fondo dell'anteprima nella scheda
ROSSO = []


def a(*args, binario=False):
    r = subprocess.run([ADB, "-s", S, *args], capture_output=True)
    return r.stdout if binario else r.stdout.decode(errors="replace")


def foto(nome):
    im = Image.open(io.BytesIO(a("exec-out", "screencap", "-p", binario=True))).convert("RGB")
    im.save(f"/tmp/misura-schermi-{nome}.png")
    return im


def nodi():
    a("shell", "uiautomator", "dump", "/sdcard/ms.xml")
    xml = a("shell", "cat", "/sdcard/ms.xml")
    out = []
    for m in re.finditer(r"<node ([^>]*?)/?>", xml):
        at = dict(re.findall(r'(\w[\w-]*)="([^"]*)"', m.group(1)))
        if at.get("package") != PKG:
            continue
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", at["bounds"]))
        out.append(dict(testo=at.get("text", ""), classe=at.get("class", ""), scorre=at.get("scrollable") == "true", b=(x1, y1, x2, y2)))
    return out


def gesti():
    t = a("shell", "dumpsys", "window")
    ys = [int(m.group(1)) for m in re.finditer(r"type=navigationBars frame=\[\d+,(\d+)\]", t)]
    return min(ys) if ys else None


def schermo():
    w, h = re.search(r"(\d+)x(\d+)", a("shell", "wm", "size")).groups()
    return int(w), int(h)


def tocca(b):
    a("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))


def trova(testo, cima=500):
    """La scheda col nome, cercata nella stanza («All» + campo «Search», come fa chi usa l'app): scorrere 1858 schede non finiva mai."""
    for t in ("All", "Search"):
        n = next((n for n in nodi() if n["testo"] == t), None)
        if not n: return None
        tocca(n["b"]); time.sleep(1.2)
    a("shell", "input", "text", "'" + testo.replace(" ", "%s") + "'"); time.sleep(1.5)
    a("shell", "input", "keyevent", "66"); time.sleep(1)   # «fatto»: la tastiera si chiude
    W, H = schermo()
    for _ in range(8):
        for n in nodi():
            if n["testo"] in (testo, "✓ " + testo) and n["classe"].endswith("TextView") and cima < n["b"][1] and n["b"][3] < H - 150: return n
        a("shell", "input", "swipe", str(W // 2), str(H * 3 // 4), str(W // 2), str(H // 2), "900"); time.sleep(1.2)
    return None


def apri_casa():
    a("shell", "input", "keyevent", "KEYCODE_WAKEUP"); a("shell", "wm", "dismiss-keyguard")   # schermo spento = nessun nodo
    a("shell", "am", "force-stop", PKG)
    a("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(5)


def apri_stanza(programma):
    apri_casa()
    n = next((n for n in nodi() if n["testo"] == programma), None)
    if not n:
        ROSSO.append(f"casa: non trovo la porta {programma}"); return False
    tocca(n["b"]); time.sleep(4)
    return True


def voce(programma, nome):
    return max((v for v in INDICE if v["programma"] == programma and v["nome"] == nome), key=lambda v: v["quando"])   # più d'uno: la stanza mostra prima il più nuovo


def riquadro(im, box, sfondo, soglia=40):
    """Il rettangolo dei pixel diversi dallo sfondo dentro box: (x1, y1, x2, y2) esclusivo."""
    x1, y1, x2, y2 = box
    px = im.load()
    def diverso(p): return sum(abs(c - s) for c, s in zip(p, sfondo)) > soglia
    m = 0 if (x2 - x1) > 900 else 45   # nella scheda: gli angoli arrotondati (fuori = altro colore) non contano
    xs = [x for x in range(x1, x2) if any(diverso(px[x, y]) for y in range(y1 + m, y2 - m, 3))]
    ys = [y for y in range(y1, y2) if any(diverso(px[x, y]) for x in range(x1 + m, x2 - m, 3))]
    return (xs[0], ys[0], xs[-1] + 1, ys[-1] + 1) if xs and ys else None


def misura_casa():
    apri_casa()
    N = nodi(); G = gesti(); W, H = schermo()
    foto("casa")
    alto = max(n["b"][3] for n in N if n["b"][3] - n["b"][1] < H - 100)
    scorrono = [n["classe"] for n in N if n["scorre"]]
    porte = [t for t in ("FilmCraft", "PhotoCraft", "DesignCraft", "Aseprite", "Blender", "Godot", "Upload material") if any(n["testo"].upper() == t.upper() for n in N)]
    ok = alto <= G and not scorrono and len(porte) == 7
    print(f"casa: schermo {W}×{H} px, barra dei gesti da {G} px · fondo del contenuto {alto} px → margine {G - alto} px · "
          f"nodi che scorrono: {len(scorrono)} · pezzi visibili {len(porte)}/7 → {'VERDE' if ok else 'ROSSO'}")
    if not ok: ROSSO.append("casa")


def misura_anteprime():
    if len(ANTEPRIME) < 3: ROSSO.append(f"anteprime: nell'indice mancano schede da misurare ({len(ANTEPRIME)}/3)")
    for programma, nome in ANTEPRIME:
        v = voce(programma, nome)
        src = Image.open(os.path.join(TASCA, "anteprime", v["anteprima"]))
        if not apri_stanza(programma): continue
        n = trova(nome, cima=900)
        if not n: ROSSO.append(f"anteprima {nome}: scheda non trovata"); continue
        img = min((m for m in nodi() if m["classe"].endswith("ImageView") and abs(m["b"][3] - n["b"][1]) < 60 and m["b"][0] <= n["b"][0] <= m["b"][2]),
                  key=lambda m: abs(m["b"][3] - n["b"][1]), default=None)
        im = foto("anteprima-" + re.sub(r"\W", "_", nome))
        if not img: ROSSO.append(f"anteprima {nome}: immagine non trovata"); continue
        x1, y1, x2, y2 = img["b"]
        r = riquadro(im, (x1, y1, x2, y2), SFONDO_SCHEDA, soglia=12)
        sw, sh = src.size
        if not r: ROSSO.append(f"anteprima {nome}: niente disegnato"); continue
        dw, dh = r[2] - r[0], r[3] - r[1]
        k = max(dw / sw, dh / sh)
        intero = programma == "Aseprite" and abs(dw - round(k) * sw) <= 1 and abs(dh - round(k) * sh) <= 1
        ok = k <= 1.02 or intero
        print(f"anteprima «{nome}» ({programma}): PC {sw}×{sh} px · scheda {x2 - x1}×{y2 - y1} px · disegnata {dw}×{dh} px → "
              f"×{k:.2f}{' intero, pixel netti' if intero else (' (mai ingrandita)' if k <= 1.02 else ' INGRANDITA col filtro')} → {'VERDE' if ok else 'ROSSO'}")
        if not ok: ROSSO.append(f"anteprima {nome}")


def misura_visore():
    W, H = schermo()
    if len(VISORE) < 3: ROSSO.append(f"visore: nell'indice mancano schede da misurare ({len(VISORE)}/3)")
    for programma, nome in VISORE:
        v = voce(programma, nome)
        copia = Image.open(os.path.join(TASCA, "copie", v["copia"]))
        cw, ch = copia.size
        if not apri_stanza(programma): continue
        n = trova(nome, cima=900)
        if not n: ROSSO.append(f"visore {nome}: scheda non trovata"); continue
        tocca((n["b"][0], n["b"][1] - 150, n["b"][2], n["b"][1] - 150)); time.sleep(7)
        im = foto("visore-" + re.sub(r"\W", "_", nome))
        r = riquadro(im, (0, 0, W, H), SFONDO_VISORE, soglia=24)
        if not r: ROSSO.append(f"visore {nome}: niente disegnato"); continue
        sx, sy, ex, ey = r
        dw, dh = ex - sx, ey - sy
        forma = abs((dw / dh) / (cw / ch) - 1)
        # tagliato = la forma disegnata è più stretta/bassa della copia, o l'immagine tocca il bordo (non si sa cosa c'è oltre)
        taglio = {"sinistra": 0 if sx > 0 else None, "destra": 0 if ex < W else None, "sopra": 0 if sy > 0 else None, "sotto": 0 if ey < H else None}
        if forma > 0.01:
            if dw / dh < cw / ch: taglio["sinistra" if sx == 0 else "destra"] = round(dh * cw / ch - dw)
            else: taglio["sopra" if sy == 0 else "sotto"] = round(dw * ch / cw - dh)
        ok = all(t == 0 for t in taglio.values())
        print(f"visore «{nome}» ({programma}, copia {cw}×{ch}): immagine {dw}×{dh} px a x {sx}-{ex}, y {sy}-{ey} su {W}×{H} · "
              f"sfondo ai lati sx {sx} dx {W - ex} su {sy} giù {H - ey} px · tagliati " +
              " ".join(f"{k} {'?' if t is None else t}" for k, t in taglio.items()) + f" px · forma ±{forma * 100:.1f}% → {'VERDE' if ok else 'ROSSO'}")
        if not ok: ROSSO.append(f"visore {nome}")
        a("shell", "input", "keyevent", "4"); time.sleep(1)


def misura_bordi():
    """Il primo px a sinistra di ogni riga: testa, stato, filtri, ricerca, prima scheda, bottone."""
    def riga(N, che): return next((n["b"][0] for n in N if che(n)), None)
    def scheda(N): return min((n["b"][0] for n in N if n["classe"].endswith("ImageView") and n["b"][2] - n["b"][0] > 300), default=None)
    visti = {}
    apri_casa(); N = nodi()
    visti["casa"] = {"titolo": riga(N, lambda n: n["testo"] == "151 Editor"), "stato": riga(N, lambda n: n["testo"].startswith(("Updated", "Checking", "Offline"))),
                     "porta": min((n["b"][0] for n in N if n["classe"].endswith("LinearLayout") and 300 < n["b"][2] - n["b"][0] < 600), default=None),
                     "bottone": riga(N, lambda n: n["testo"] == "Upload material")}
    tocca(next(n["b"] for n in N if n["testo"] == "Upload material")); time.sleep(2); N = nodi()
    visti["material"] = {"freccia": riga(N, lambda n: n["testo"] == "‹"), "stato": riga(N, lambda n: n["testo"].startswith(("Updated", "Checking", "Offline"))),
                         "scheda": scheda(N), "bottone": riga(N, lambda n: n["testo"] == "+ New upload")}
    if not apri_stanza("Aseprite"): return
    N = nodi()
    visti["stanza"] = {"freccia": riga(N, lambda n: n["testo"] == "‹"), "stato": riga(N, lambda n: n["testo"].startswith(("Updated", "Checking", "Offline"))),
                       "filtri": riga(N, lambda n: n["testo"] == "To do"), "ricerca": riga(N, lambda n: n["classe"].endswith("EditText")), "scheda": scheda(N)}
    tutti = {x for s in visti.values() for x in s.values() if x is not None}
    manca = [f"{k}.{q}" for k, s in visti.items() for q, x in s.items() if x is None and not (k == "material" and q == "scheda")]   # nessun caricamento = nessuna scheda
    ok = max(tutti) - min(tutti) <= 1 and not manca
    print(f"bordi: {visti} px{' · mancano ' + ', '.join(manca) if manca else ''} → {'VERDE' if ok else 'ROSSO'}")
    if not ok: ROSSO.append("bordi")
    # la selezione: la ricerca e la prima scheda restano allo stesso px
    def alto(N): return next((n["b"][1] for n in N if n["classe"].endswith("EditText")), None)
    b = next(n["b"] for n in N if n["classe"].endswith("ImageView") and n["b"][2] - n["b"][0] > 300)
    x, y = str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)
    a("shell", "input", "swipe", x, y, x, y, "800"); time.sleep(1); M = nodi()
    if not any(n["testo"] == "1 selected" for n in M): ROSSO.append("selezione non aperta"); return
    salto = alto(M) - alto(N)
    print(f"selezione: la pagina si muove di {salto} px → {'VERDE' if salto == 0 else 'ROSSO'}")
    if salto: ROSSO.append("selezione")
    a("shell", "input", "keyevent", "4")


print("versione:", re.search(r"versionName=\S+", a("shell", "dumpsys", "package", PKG)).group(0), "·", S)
if "casa" in PEZZI: misura_casa()
if "anteprime" in PEZZI: misura_anteprime()
if "visore" in PEZZI: misura_visore()
if "bordi" in PEZZI: misura_bordi()
print("ROSSO: " + ", ".join(ROSSO) if ROSSO else "TUTTO VERDE")
sys.exit(1 if ROSSO else 0)
