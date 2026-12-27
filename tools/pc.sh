#!/usr/bin/env bash
# 151 Editor per PC = la porta ai programmi veri (#8ahp): la apre (menu di Plasma → 151 Editor).
# Regola (#r9zr 20/12: «I tried opening the editor twice on pc and it does not open»):
# il clic NON costruisce MAI. Prima ricostruiva con gradle ogni volta che pc/src era più nuovo
# del binario: le sessioni toccano pc/src ogni giorno, quindi il clic restava minuti in silenzio
# (gradle --no-daemon su portatile caldo, in coda alla build di una sessione, earlyoom uccide java).
# Binario presente → si apre subito, anche se vecchio: lo ricostruisce la sessione padrona a ogni consegna.
# Binario assente (prima installazione / build pulita) → lo costruisce, poi lo apre.
# Traccia in /tmp/151-editor-pc.log (una riga per clic: avvio|costruisco) per capire un fallimento muto.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="$HOME/jdk21"
APP=pc/build/compose/binaries/main/app/pc/bin/pc
LOG=/tmp/151-editor-pc.log
if [ -x "$APP" ]; then
  echo "$(date '+%Y-%m-%d %H:%M:%S') avvio" >> "$LOG" || true
  exec "$APP" "$@"
fi
echo "$(date '+%Y-%m-%d %H:%M:%S') costruisco" >> "$LOG" || true
nice -n 19 ./gradlew --no-daemon -q :pc:createDistributable
exec "$APP" "$@"
