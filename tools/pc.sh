#!/usr/bin/env bash
# 151 Editor per PC = la porta ai programmi veri: la apre.
# Regola: il clic NON costruisce MAI (una build di gradle può durare minuti in silenzio).
# Binario presente → si apre subito, anche se vecchio: si ricostruisce a mano con
# `./gradlew :pc:createDistributable`. Binario assente → lo costruisce, poi lo apre.
# Serve un JDK 21 (JAVA_HOME o java nel PATH) solo per costruire.
# Traccia in /tmp/151-editor-pc.log (una riga per clic: avvio|costruisco) per capire un fallimento muto.
set -euo pipefail
cd "$(dirname "$0")/.."
APP=pc/build/compose/binaries/main/app/pc/bin/pc
LOG=/tmp/151-editor-pc.log
if [ -x "$APP" ]; then
  echo "$(date '+%Y-%m-%d %H:%M:%S') avvio" >> "$LOG" || true
  exec "$APP" "$@"
fi
echo "$(date '+%Y-%m-%d %H:%M:%S') costruisco" >> "$LOG" || true
nice -n 19 ./gradlew --no-daemon -q :pc:createDistributable
exec "$APP" "$@"
