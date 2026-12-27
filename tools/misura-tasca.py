#!/usr/bin/env python3
"""tools/misura-tasca.py — la tasca sull'A52s con la Box vera (#ap18): quanto dura «Checking the Box…» e quante schede
restano senza anteprima.

  TELEFONO=<seriale adb> python3 tools/misura-tasca.py [--freddo] [--stanza Aseprite] [--attesa 8] [--dorme 0] [--cestina NOME]

--freddo: svuota la cache di QUESTA app e basta (le anteprime si riscaricano dalla Box, la consegna resta).
Esce con: «checking_s=<s> vuote=<n>/<tot>» (tot = schede viste scorrendo tutta la stanza su «All», dopo --attesa s).
--dorme N: prima apre la stanza, va in background N s, poi torna (la connessione vecchia: il caso del S24 del 18/12).
--cestina NOME: alla fine tieni premuto → «Trash» → «Move to Trash» sulla scheda NOME (un file di prova!) e i ms finché la scheda non c'è più.
Una scheda è vuota se la sua immagine è un colore solo (deviazione < 2 su 255) 1,5 s dopo essersi fermata.
exit 1: nessuna scheda vista, una scheda vuota, o «Checking» oltre 20 s. Solo A52s, mai il S24.
"""
import argparse, io, re, subprocess, sys, time, xml.etree.ElementTree as ET

TELEFONO = __import__('os').environ.get("TELEFONO") or sys.exit("manca il telefono: TELEFONO=<seriale adb, es. indirizzo:5555> python3 tools/misura-tasca.py …")
ADB = [f"{__import__('os').path.expanduser('~')}/Android/Sdk/platform-tools/adb", "-s", TELEFONO]
P = "com.the151universe.art"


def sh(*a, binario=False):
    r = subprocess.run(ADB + ["shell", *a] if not binario else ADB + ["exec-out", *a], capture_output=True, timeout=60)
    return r.stdout if binario else r.stdout.decode(errors="replace")


def albero():
    for _ in range(3):
        sh("uiautomator", "dump", "/sdcard/ap18.xml")
        x = sh("cat", "/sdcard/ap18.xml")
        if x.startswith("<?xml"):
            return ET.fromstring(x)
        time.sleep(0.3)
    raise SystemExit("uiautomator non risponde")


def sveglia():
    """Schermo acceso e sbloccato (l'A52s non ha codice: una strisciata in su); dorme = schermo nero, niente da leggere."""
    sh("input", "keyevent", "KEYCODE_WAKEUP"); time.sleep(0.6)
    if "isKeyguardShowing=true" in sh("dumpsys", "window"):
        sh("input", "swipe", "540", "1800", "540", "600", "200"); time.sleep(0.8)


def bounds(n):
    return tuple(map(int, re.findall(r"\d+", n.get("bounds"))))


def testi(t):
    return [n.get("text") for n in t.iter("node") if n.get("text")]


def tocca_testo(t, s):
    for n in t.iter("node"):
        if n.get("text") == s:
            a, b, c, d = bounds(n); sh("input", "tap", str((a + c) // 2), str((b + d) // 2)); return True
    return False


def schede(t):
    """(nome, bounds dell'immagine) per ogni scheda visibile: un LinearLayout con l'anteprima (un FrameLayout: immagine e casella) + due TextView."""
    out = []
    for n in t.iter("node"):
        if n.get("class") != "android.widget.LinearLayout":
            continue
        figli = list(n)
        if len(figli) == 3 and figli[0].get("class") == "android.widget.FrameLayout" and figli[1].get("class") == "android.widget.TextView":
            a, b, c, d = bounds(figli[0])
            if d - b > 300:   # immagine intera sullo schermo (110 dp)
                out.append((figli[1].get("text") + "|" + figli[2].get("text"), (a, b, c, d)))
    return out


def vuota(img, box):
    from PIL import ImageStat
    a, b, c, d = box
    s = ImageStat.Stat(img.crop((a + 4, b + 4, c - 4, d - 4)).convert("L"))
    return s.stddev[0] < 2


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--freddo", action="store_true"); ap.add_argument("--stanza", default="Aseprite")
    ap.add_argument("--attesa", type=float, default=8); ap.add_argument("--dorme", type=float, default=0)
    ap.add_argument("--cestina")
    o = ap.parse_args()
    from PIL import Image
    sveglia()
    sh("am", "force-stop", P); time.sleep(1)
    if o.freddo:
        sh("pm", "clear", "--cache-only", P)
    if o.dorme:
        sh("am", "start", "-n", f"{P}/.TascaActivity"); time.sleep(1.5)
        if not tocca_testo(albero(), o.stanza): raise SystemExit("stanza non trovata")
        time.sleep(6); sh("input", "keyevent", "KEYCODE_HOME")
        fine = time.time() + o.dorme
        while time.time() < fine: time.sleep(min(20, max(0, fine - time.time()))); sh("input", "keyevent", "KEYCODE_WAKEUP")
        sveglia()
        t0 = time.time()
        sh("am", "start", "-n", f"{P}/.TascaActivity")   # torna dov'era: la stessa stanza
        time.sleep(0.5)
    else:
        t0 = time.time()
        sh("am", "start", "-n", f"{P}/.TascaActivity")
        time.sleep(1.5)
        if not tocca_testo(albero(), o.stanza):
            raise SystemExit("stanza non trovata")
    t_stanza = time.time()
    checking = None
    while time.time() - t0 < 120:
        tt = testi(albero())
        if not any(x.startswith("Checking the Box") for x in tt):
            checking = time.time() - t0; break
        sh("input", "keyevent", "KEYCODE_WAKEUP")   # lo schermo si spegne a 60 s
        time.sleep(0.5)
    stato = next((x for x in testi(albero()) if x.startswith(("Updated", "Offline", "The Box", "This phone"))), "?")
    time.sleep(max(0, o.attesa - (time.time() - t_stanza)))
    tocca_testo(albero(), "All"); time.sleep(1)
    viste, vuote, fermo = {}, set(), 0
    while fermo < 2:
        time.sleep(0.7); t = albero(); img = Image.open(io.BytesIO(sh("screencap", "-p", binario=True)))
        prima = len(viste)
        for nome, box in schede(t):
            if nome not in viste:
                viste[nome] = box
                if vuota(img, box): vuote.add(nome)
        fermo = fermo + 1 if len(viste) == prima else 0
        sh("input", "swipe", "540", "2000", "540", "900", "300"); time.sleep(0.8)
    print(f"checking_s={'%.1f' % checking if checking is not None else '>120'} stato=«{stato}» vuote={len(vuote)}/{len(viste)}")
    for v in sorted(vuote): print("  vuota:", v)
    if o.cestina:
        cestina(o.cestina)
    rosso = [r for r, si in (("nessuna scheda vista", not viste), (f"{len(vuote)} schede vuote", vuote), ("«Checking» oltre 20 s", checking is None or checking > 20)) if si]
    print("ROSSO: " + ", ".join(rosso) if rosso else "VERDE")
    sys.exit(1 if rosso else 0)


def cestina(nome):
    from PIL import Image, ImageChops
    for _ in range(40):   # la scheda in cima alla lista
        t = albero()
        x = [n for n in t.iter("node") if n.get("text") == nome]
        if x: break
        sh("input", "swipe", "540", "900", "540", "2000", "200"); time.sleep(0.5)
    else:
        raise SystemExit(f"scheda «{nome}» non trovata")
    a, b, c, d = bounds(x[0])
    sh("input", "swipe", str((a + c) // 2), str(b - 100), str((a + c) // 2), str(b - 100), "800"); time.sleep(1)   # tieni premuto
    if not tocca_testo(albero(), "Trash"): raise SystemExit("la barra della selezione non ha Trash")
    time.sleep(1)
    t = albero()
    bott = [n for n in t.iter("node") if n.get("text", "").lower() == "move to trash" and n.get("class", "").endswith("Button")]
    if not bott: raise SystemExit("finestra di conferma non trovata")
    p, q, r, s_ = bounds(bott[0])
    t0 = time.time(); sh("input", "tap", str((p + r) // 2), str((q + s_) // 2)); print(f"tocco alle {t0:.2f}")
    while time.time() - t0 < 30:
        if not any(n.get("text") == nome for n in albero().iter("node")):
            print(f"cestina: «{nome}» sparita entro {int((time.time() - t0) * 1000)} ms dal tocco (limite alto: comprende la lettura dello schermo)")
            return
    print(f"cestina: «{nome}» ancora lì dopo 30 s")


if __name__ == "__main__":
    main()
