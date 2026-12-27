#!/usr/bin/env bash
# tools/misura-a52s.sh — fluidità del telefono (#fs18), con la tasca installata: misura la tasca sull'A52s: avvio a freddo, poi 2 giri Casa → stanza → scorri ×2 → indietro; gfxinfo
# Uso: TELEFONO=<seriale adb> bash tools/misura-a52s.sh   (nessun indirizzo fisso: senza, si ferma qui)
: "${TELEFONO:?manca il telefono: TELEFONO=<seriale adb, es. indirizzo:5555> bash tools/misura-a52s.sh}"
A="$HOME/Android/Sdk/platform-tools/adb -s $TELEFONO"; P=com.the151universe.art
$A shell input keyevent KEYCODE_WAKEUP; $A shell am force-stop $P; sleep 1
$A shell am start -W -n $P/.TascaActivity | grep -E 'TotalTime'
$A shell dumpsys gfxinfo $P reset >/dev/null
for g in 1 2; do for xy in "290 500" "787 500" "290 1100" "787 1100" "290 1700"; do
  $A shell input tap $xy; sleep 1.2
  $A shell input swipe 540 1900 540 700 150; sleep 0.6; $A shell input swipe 540 1900 540 700 150; sleep 0.6
  $A shell input keyevent KEYCODE_BACK; sleep 0.8
done; done
G=$($A shell dumpsys gfxinfo $P)
echo "$G" | grep -E '^(Total frames rendered|Janky frames:|50th|90th|95th|99th|Number Slow UI|Number Slow bitmap|Number Frame deadline)' | tr '\n' ';'; echo
# ROSSO: niente misurato, più del 5% di fotogrammi in ritardo, o p99 oltre 32 ms (24/12: 1,3%, 14 ms)
echo "$G" | awk '/^Total frames rendered/{n=$4} /^Janky frames:/{gsub(/[(%)]/,"",$4); j=$4} /^99th percentile/{gsub(/[^0-9]/,"",$3); p=$3}
  END { ok=(n>200 && j+0<=5 && p+0>0 && p+0<=32); print (ok?"VERDE":"ROSSO") ": " n+0 " fotogrammi, " j "% in ritardo, p99 " p " ms"; exit !ok }'
