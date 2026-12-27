#!/usr/bin/env bash
# uso: tools/misura-pc.sh [cartella-app] [out.json] — fluidità del PC (#fs18): blocchi >50 ms girando fra le stanze; — la porta in un desktop virtuale (stesso PC, stessa Box), niente sullo schermo vero
# Schermo finto SOLO dentro dbus-run-session con HOME finta (scheda 151-art «Trappole», 19/12: sul bus vero KDE riscriveva i DPI
# di tutto il sistema); della config vera solo porta.json; la cache delle anteprime è una COPIA di quella vera (calda come lei,
# ma la vera non si scrive mai da una casa finta: il 24/12 una misura ci aveva lasciato 15 `.none` veri in DesignCraft).
APP="$(realpath "${1:-$(dirname "$0")/../pc/build/compose/binaries/main/app/pc}")/bin/pc"; OUT="$(realpath -m "${2:-/tmp/editor-misura.json}")"
FINTA="$(mktemp -d "$HOME/.cache/misura-pc-XXXXXX")"; trap 'rm -rf "$FINTA"' EXIT
mkdir -p "$FINTA/home/.config/151-editor" "$FINTA/run"; chmod 700 "$FINTA/run"
cp "$HOME/.config/151-editor/porta.json" "$FINTA/home/.config/151-editor/"
mkdir -p "$FINTA/cache"; [ -d "$HOME/.cache/151-editor" ] && cp -a --reflink=auto "$HOME/.cache/151-editor" "$FINTA/cache/"
env -i PATH="$PATH" HOME="$FINTA/home" XDG_CONFIG_HOME="$FINTA/home/.config" XDG_CACHE_HOME="$FINTA/cache" XDG_RUNTIME_DIR="$FINTA/run" \
  timeout 120 dbus-run-session -- kwin_wayland --virtual --xwayland --width 1920 --height 1080 --socket fs18-$$ --exit-with-session "$APP --misura $OUT" >/tmp/editor-misura-kwin-$$.log 2>&1
cat "$OUT" 2>/dev/null | python3 -c 'import json,sys; d=json.load(sys.stdin); print(json.dumps(d))' || tail -5 /tmp/editor-misura-kwin-$$.log
