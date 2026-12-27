#!/usr/bin/env bash
# uso: tools/foto-pc.sh <out.png> [porta] — la foto della porta del PC su uno schermo finto 1920×1080, mai su quello vero.
# Regola (#4whs 19/12, scheda 151-art «Trappole»): uno schermo finto (kwin_wayland --virtual) SOLO dentro dbus-run-session con
# HOME finta: sul bus vero KDE riscrive i DPI di tutto il sistema. Qui HOME, config e cache sono in una cartella usa-e-getta;
# della config vera si copia solo porta.json (dove stanno i progetti), in sola lettura per l'app.
# [porta]: vuoto = la Casa; un nome (Drawings, Blender…) = l'app si apre già lì (`--stanza`; un clic finto chiede il permesso a KDE).
# La foto la fa spectacle dentro la sessione finta (import -window root su Xwayland non prende niente).
set -euo pipefail
OUT="$(realpath -m "${1:?uso: foto-pc.sh out.png [porta]}")"; PORTA="${2:-}"
APP="$(cd "$(dirname "$0")/.." && pwd)/pc/build/compose/binaries/main/app/pc/bin/pc"
[ -x "$APP" ] || { echo "manca il binario del PC: ./gradlew :pc:createDistributable"; exit 1; }
FINTA="$(mktemp -d "$HOME/.cache/foto-pc-XXXXXX")"
trap 'cp "$FINTA/kwin.log" /tmp/foto-pc-kwin.log 2>/dev/null; rm -rf "$FINTA"' EXIT
mkdir -p "$FINTA/home/.config/151-editor" "$FINTA/cache" "$FINTA/run"; chmod 700 "$FINTA/run"
cp "$HOME/.config/151-editor/porta.json" "$FINTA/home/.config/151-editor/"
cat > "$FINTA/dentro.sh" <<EOF
#!/usr/bin/env bash
"$APP" ${PORTA:+--stanza "$PORTA"} & A=\$!
sleep 20
spectacle -b -n -f -o "$OUT" || echo "spectacle uscito \$?"; sleep 3
kill \$A
EOF
chmod +x "$FINTA/dentro.sh"
env -i PATH="$PATH" HOME="$FINTA/home" XDG_CONFIG_HOME="$FINTA/home/.config" XDG_CACHE_HOME="$FINTA/cache" XDG_RUNTIME_DIR="$FINTA/run" \
  JAVA_HOME="${JAVA_HOME:-$HOME/jdk21}" timeout 120 dbus-run-session -- \
  kwin_wayland --virtual --xwayland --width 1920 --height 1080 --socket foto-pc-$$ --exit-with-session "$FINTA/dentro.sh" >"$FINTA/kwin.log" 2>&1 || true
[ -s "$OUT" ] && echo "foto: $OUT" || { echo "nessuna foto"; tail -5 "$FINTA/kwin.log"; exit 1; }
