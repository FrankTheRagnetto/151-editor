#!/usr/bin/env bash
# uso: tools/misura-pc.sh [cartella-app] [out.json] — fluidità del PC: blocchi >50 ms girando fra le stanze; — la porta in un desktop virtuale, niente sul tuo schermo
# Schermo finto SOLO dentro dbus-run-session con HOME finta (sul bus vero KDE riscrive i DPI
# di tutto il sistema); della config vera solo porta.json, la cache delle anteprime quella vera (misura a cache calda, come prima).
APP="$(realpath "${1:-$(dirname "$0")/../pc/build/compose/binaries/main/app/pc}")/bin/pc"; OUT="$(realpath -m "${2:-/tmp/editor-misura.json}")"
FINTA="$(mktemp -d "$HOME/.cache/misura-pc-XXXXXX")"; trap 'rm -rf "$FINTA"' EXIT
mkdir -p "$FINTA/home/.config/151-editor" "$FINTA/run"; chmod 700 "$FINTA/run"
cp "$HOME/.config/151-editor/porta.json" "$FINTA/home/.config/151-editor/"
env -i PATH="$PATH" HOME="$FINTA/home" XDG_CONFIG_HOME="$FINTA/home/.config" XDG_CACHE_HOME="$HOME/.cache" XDG_RUNTIME_DIR="$FINTA/run" \
  timeout 120 dbus-run-session -- kwin_wayland --virtual --xwayland --width 1920 --height 1080 --socket misura-$$ --exit-with-session "$APP --misura $OUT" >/tmp/editor-misura-kwin-$$.log 2>&1
cat "$OUT" 2>/dev/null | python3 -c 'import json,sys; d=json.load(sys.stdin); print(json.dumps(d))' || tail -5 /tmp/editor-misura-kwin-$$.log
