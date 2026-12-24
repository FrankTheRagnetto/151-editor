#!/usr/bin/env python3
"""Consegna UNA volta l'accesso alla Box a un'app (Health o Editor) su UN apparecchio, via cavo.

Come funziona:
  - parametrico per app: health → GET /health-setup sulla porta 47151, editor → /editor-setup sulla 47152;
  - UNA chiave per apparecchio e per app (~/.ssh/the151-box-<app>-<dev>, ecdsa-nistp256 PEM): la si toglie dalla Box
    senza toccare gli altri. Se non c'è la si fa, si stampa SOLO il percorso della .pub da mettere fra le chiavi del
    sotto-account, e ci si ferma (exit 3): una chiave che la Box non conosce non si consegna;
  - le impronte della Box lette ora (ssh-keyscan): porta 23 (ecdsa) e, se la porta è 23, anche la riserva 22 (rsa);
  - solo 127.0.0.1: il telefono ci arriva col cavo (`adb -s <seriale> reverse`, messo e tolto da qui con --seriale).
Cosa consegna (JSON, solo in memoria, mai su disco né a schermo): app, host, port, user, base, key, known, dev, dir.
I file sulla Box sono in chiaro (gzip): niente chiave dei dati.
Quanto: alla prima consegna riuscita si spegne; se no da sola dopo --secondi. Nel registro solo «consegnato».

Uso (i valori della Box solo dentro variabili, mai scritti nel comando):
  H=<host della Box> U=<utente> B=<cartella base>   (presi da dove tieni le tue credenziali)
  BOX_HOST="$H" BOX_PORT=23 BOX_USER="$U" BOX_BASE="$B" \\
    python3 tools/box-consegna.py editor phone [--prova] [--seriale <seriale adb>] [--secondi 600]
"""
import argparse, http.server, json, os, re, shutil, subprocess, sys, threading

APPS = {"health": 47151, "editor": 47152}
ADB = shutil.which("adb") or os.path.join(os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Android/Sdk"), "platform-tools/adb")
DOVE = {"health": "Settings › Box › «Connect to the Box»", "editor": "tocca «This phone is not connected to the Box»"}

ap = argparse.ArgumentParser()
ap.add_argument("app", choices=sorted(APPS))
ap.add_argument("dev", help="nome dell'apparecchio: minuscole, cifre, trattini (phone, tablet, pc)")
ap.add_argument("--prova", action="store_true", help="cartella di prova (<base>/<app>/prova) invece di quella vera (dati)")
ap.add_argument("--seriale", help="adb: mette e poi toglie il reverse sulla porta della consegna")
ap.add_argument("--secondi", type=int, default=600)
a = ap.parse_args()
if not re.fullmatch(r"[a-z0-9-]{1,32}", a.dev):
    sys.exit("nome dell'apparecchio non valido")

port = APPS[a.app]
host, user = os.environ["BOX_HOST"], os.environ["BOX_USER"]
box_port = int(os.environ.get("BOX_PORT", "23"))
base = os.environ.get("BOX_BASE", "").strip("/")

chiave = os.path.expanduser(f"~/.ssh/the151-box-{a.app}-{a.dev}")
if not os.path.exists(chiave):
    subprocess.run(["ssh-keygen", "-q", "-t", "ecdsa", "-b", "256", "-m", "PEM", "-N", "", "-C", f"the151-box-{a.app}-{a.dev}",
                    "-f", chiave], check=True)
    print(f"chiave nuova: metti {chiave}.pub fra le chiavi del sotto-account della Box, poi rilancia", flush=True)
    sys.exit(3)

def impronte(p, tipi):
    r = subprocess.run(["ssh-keyscan", "-t", tipi, "-p", str(p), host], capture_output=True, text=True, timeout=30).stdout
    return [l for l in r.splitlines() if l and not l.startswith("#")]

known = [l for l in impronte(box_port, "ecdsa,rsa") if " ecdsa-sha2-nistp521 " in l or " ssh-rsa " in l]
if box_port == 23:
    known += [l for l in impronte(22, "rsa") if " ssh-rsa " in l]
if not known:
    sys.exit("impronta della Box non letta")

payload = json.dumps({"app": a.app, "host": host, "port": box_port, "user": user, "base": base,
                      "key": open(chiave).read(), "known": "\n".join(known) + "\n",
                      "dev": a.dev, "dir": "prova" if a.prova else "dati"}).encode()

if a.seriale:
    subprocess.run([ADB, "-s", a.seriale, "reverse", f"tcp:{port}", f"tcp:{port}"], check=True, capture_output=True)

class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, *x): pass  # niente registro delle richieste: dentro c'è la chiave
    def do_GET(self):
        ip = self.client_address[0].removeprefix("::ffff:")
        if self.path != f"/{a.app}-setup" or ip != "127.0.0.1":
            self.send_response(404); self.end_headers(); return
        self.send_response(200); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload))); self.send_header("Cache-Control", "no-store"); self.end_headers()
        self.wfile.write(payload); self.wfile.flush()
        print("consegnato", flush=True)
        threading.Thread(target=srv.shutdown, daemon=True).start()

srv = http.server.ThreadingHTTPServer(("127.0.0.1", port), H)
t = threading.Timer(a.secondi, srv.shutdown); t.daemon = True; t.start()
print(f"in attesa su 127.0.0.1:{port} per {a.secondi} s: sull'apparecchio, {DOVE[a.app]}", flush=True)
try:
    srv.serve_forever()
finally:
    if a.seriale:
        subprocess.run([ADB, "-s", a.seriale, "reverse", "--remove", f"tcp:{port}"], capture_output=True)
os._exit(0)
