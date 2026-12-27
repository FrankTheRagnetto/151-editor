#!/usr/bin/env python3
"""Un gioco Godot per la tasca del telefono (#gd4p): esporta-gioco.py <project.godot> <uscita.zip> [godot]

Il gioco si esporta per il web da una COPIA (la cartella vera non si tocca mai: Godot riscrive project.godot e .godot/
di un gioco fatto con un'altra versione), con un preset nostro: senza thread, perché il visore del telefono (WebView)
non li ha. Lo zip tiene index.html e i suoi file: il telefono lo apre da solo, senza rete.
Esce 0 solo con lo zip intero; 3 = gioco troppo grande; 4 = Godot non ha esportato (mancano i modelli d'esportazione?).
"""
import json, os, re, shutil, subprocess, sys, tempfile, zipfile

TETTO_MB = 400          # oltre, la copia e l'importazione tengono il PC per decine di minuti: niente copia
ETC2 = "textures/vram_compression/import_etc2_astc=true"
FUORI = {".git", ".godot", "build", "export", "exports", "dist", "node_modules", "__pycache__"}

PRESET = """[preset.0]

name="Tasca"
platform="Web"
runnable=true
dedicated_server=false
custom_features=""
export_filter="all_resources"
include_filter=""
exclude_filter=""
export_path=""
encrypt_pck=false
encrypt_directory=false

[preset.0.options]

custom_template/debug=""
custom_template/release=""
variant/extensions_support=false
variant/thread_support=false
vram_texture_compression/for_desktop=false
vram_texture_compression/for_mobile=true
html/export_icon=false
html/custom_html_shell=""
html/head_include=""
html/canvas_resize_policy=2
html/focus_canvas_on_start=true
html/experimental_virtual_keyboard=false
progressive_web_app/enabled=false
"""


def peso_mb(cartella):
    tot = 0
    for base, dirs, files in os.walk(cartella):
        dirs[:] = [d for d in dirs if d not in FUORI]
        for f in files:
            try: tot += os.path.getsize(os.path.join(base, f))
            except OSError: pass
    return tot / 1e6


def main():
    if len(sys.argv) < 3: print(__doc__); return 2
    progetto, uscita = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2])
    godot = sys.argv[3] if len(sys.argv) > 3 else "godot"
    gioco = os.path.dirname(progetto)
    mb = peso_mb(gioco)
    if mb > TETTO_MB: print(f"gioco di {mb:.0f} MB, oltre {TETTO_MB}: niente copia"); return 3
    # la copia di lavoro sul disco del PC (/var/tmp: /tmp è RAM), mai accanto all'uscita: quella sta sulla Box
    lavoro = tempfile.mkdtemp(prefix="151-gioco-", dir="/var/tmp" if os.path.isdir("/var/tmp") else None)
    try:
        copia, fuori = os.path.join(lavoro, "gioco"), os.path.join(lavoro, "web")
        shutil.copytree(gioco, copia, symlinks=False, ignore=lambda d, nomi: [n for n in nomi if n in FUORI])
        os.makedirs(fuori)
        with open(os.path.join(copia, "export_presets.cfg"), "w") as f: f.write(PRESET)
        # le immagini compresse come le vuole un telefono (ETC2/ASTC): Godot lo chiede al progetto, e questo è la copia
        with open(os.path.join(copia, "project.godot"), encoding="utf-8", errors="replace") as f: righe = f.read().split("\n")
        righe = [r for r in righe if not r.startswith(ETC2.split("=")[0])]
        if "[rendering]" not in righe: righe += ["", "[rendering]", ""]
        righe.insert(righe.index("[rendering]") + 1, ETC2)
        with open(os.path.join(copia, "project.godot"), "w", encoding="utf-8") as f: f.write("\n".join(righe))
        casa = dict(os.environ)
        # l'importazione, poi l'esportazione: due passi, o le risorse mai importate mancano nel pacco
        subprocess.run([godot, "--headless", "--path", copia, "--import"], env=casa, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        r = subprocess.run([godot, "--headless", "--path", copia, "--export-release", "Tasca", os.path.join(fuori, "index.html")],
                           env=casa, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        servono = ["index.html", "index.js", "index.wasm", "index.pck"]
        if any(not os.path.isfile(os.path.join(fuori, n)) or os.path.getsize(os.path.join(fuori, n)) == 0 for n in servono):
            print("\n".join(r.stdout.strip().splitlines()[-6:])); return 4
        # la misura che il gioco dichiara: il telefono gira lo schermo per un gioco largo (Godot senza misura = 1152×648)
        testo = open(progetto, encoding="utf-8", errors="replace").read()
        def misura(chiave, se_manca):
            m = re.search(r"^window/size/" + chiave + r"\s*=\s*(\d+)", testo, re.M)
            return int(m.group(1)) if m else se_manca
        with open(os.path.join(fuori, "tasca.json"), "w") as f:
            json.dump({"largo": misura("viewport_width", 1152), "alto": misura("viewport_height", 648)}, f)
        # compressione media: il wasm si dimezza, e il telefono scarica meno dalla Box
        with zipfile.ZipFile(uscita, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
            for n in sorted(os.listdir(fuori)): z.write(os.path.join(fuori, n), n)
        return 0
    finally:
        shutil.rmtree(lavoro, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
