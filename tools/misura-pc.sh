#!/usr/bin/env bash
# uso: tools/misura-pc.sh [cartella-app] [out.json] — fluidità del PC: blocchi >50 ms girando fra le stanze; — la porta in un desktop virtuale, niente sul tuo schermo
export XDG_RUNTIME_DIR=/run/user/$(id -u); unset WAYLAND_DISPLAY DISPLAY
APP="${1:-$(dirname "$0")/../pc/build/compose/binaries/main/app/pc}/bin/pc"; OUT="${2:-/tmp/editor-misura.json}"
timeout 120 kwin_wayland --virtual --xwayland --width 1920 --height 1080 --socket misura-$$ --exit-with-session "$APP --misura $OUT" >/tmp/editor-misura-kwin-$$.log 2>&1
cat "$OUT" 2>/dev/null | python3 -c 'import json,sys; d=json.load(sys.stdin); print(json.dumps(d))' || tail -5 /tmp/editor-misura-kwin-$$.log
