#!/usr/bin/env bash
# Le barre del telefono non coprono la tasca (#tb19): sull'A52s vero apre casa, una stanza e un visore,
# legge dove finiscono la barra di stato e dove comincia la barra dei gesti (dumpsys window) e dove stanno
# il primo e l'ultimo pezzo dell'app (uiautomator), e stampa gli scarti in px. Scarto < 0 = coperto → exit 1.
# Uso: bash tools/misura-barre.sh <seriale>   oppure TELEFONO=<seriale>   (foto in /tmp/misura-barre-*.png)
set -uo pipefail
ADB=~/Android/Sdk/platform-tools/adb
S=${1:-${TELEFONO:-}}
[ -n "$S" ] || { echo "manca il telefono: bash tools/misura-barre.sh <seriale adb> (o TELEFONO=<seriale>)" >&2; exit 2; }
PKG=com.the151universe.art
a() { "$ADB" -s "$S" "$@"; }
FAIL=0

barre() {   # stampa "su giu": fondo della barra di stato, cima della barra dei gesti (0 / altezza se nascoste)
  a shell dumpsys window | python3 -c '
import re,sys
t=sys.stdin.read(); su=0; giu=None
for m in re.finditer(r"type=(statusBars|navigationBars) frame=\[(\d+),(\d+)\]\[(\d+),(\d+)\] visible=(\w+)", t):
    k,x1,y1,x2,y2,vis=m.groups()
    if k=="statusBars" and vis=="true": su=max(su,int(y2))
    if k=="navigationBars": giu=int(y1) if giu is None else min(giu,int(y1))
print(su, giu if giu is not None else 99999)'
}

nodi() {    # bounds di tutti i nodi dell'app: "x1 y1 x2 y2 testo"
  a shell uiautomator dump /sdcard/mb.xml >/dev/null 2>&1
  a shell cat /sdcard/mb.xml | python3 -c '
import re,sys
for m in re.finditer(r"<node [^>]*?text=\"([^\"]*)\"[^>]*?package=\"'$PKG'\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", sys.stdin.read()):
    t,x1,y1,x2,y2=m.groups()
    if int(y2)>int(y1): print(x1,y1,x2,y2,t)'
}

misura() {  # $1 nome dello schermo
  read SU GIU < <(barre)
  N=$(nodi)
  # il contenuto: i nodi con testo (o immagini) che non sono la radice a tutto schermo
  read TOP BOT < <(echo "$N" | awk '{ if ($4-$2 < 2000) { if (min==""||$2<min) min=$2; if ($4>max) max=$4 } } END { print min, max }')
  a exec-out screencap -p > "/tmp/misura-barre-$1.png"
  if [ -z "${TOP:-}" ]; then echo "$1: nessun pezzo dell'app trovato"; FAIL=1; return; fi
  G1=$((TOP - SU)); G2=$((GIU - BOT))
  echo "$1: barra di stato finisce a ${SU} px, primo pezzo a ${TOP} px → scarto ${G1} px · ultimo pezzo a ${BOT} px, barra dei gesti da ${GIU} px → scarto ${G2} px"
  [ "$G1" -ge 0 ] && [ "$G2" -ge 0 ] || FAIL=1
}

tocca_testo() {  # tocca il centro del primo nodo con quel testo
  local r; r=$(nodi | awk -v t="$1" 'index($0, t) { print int(($1+$3)/2), int(($2+$4)/2); exit }')
  [ -n "$r" ] || { echo "non trovo «$1» sullo schermo"; FAIL=1; return 1; }
  a shell input tap $r
}

echo "versione: $(a shell dumpsys package $PKG | grep -m1 -o 'versionName=[^ ]*') · Android $(a shell getprop ro.build.version.release)"
a shell input keyevent KEYCODE_WAKEUP; a shell wm dismiss-keyguard   # schermo spento = nessun pezzo trovato (24/12)
a shell am force-stop $PKG
a shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 4; misura casa
tocca_testo "Aseprite" && { sleep 3; misura stanza; }
# la tastiera aperta dopo una ricerca non copre né la barra della selezione né l'ultima fila (#n8h6):
# cerca «a», tiene premuta la prima scheda (niente cambia: «indietro» esce), e ogni pezzo dell'app sta sopra la tastiera
if tocca_testo "Search"; then sleep 1; a shell input text a; sleep 2
  R=$(nodi | awk '$2>700 && $4-$2>200 && $3-$1<700 { print int(($1+$3)/2), int(($2+$4)/2); exit }')
  if [ -n "$R" ]; then a shell input swipe $R $R 900; sleep 1.5
    TAS=$(a shell dumpsys window | grep -m1 -E 'type=ime frame=.* visible=true' | sed -E 's/.*type=ime frame=\[[0-9]+,([0-9]+)\].*/\1/')
    N=$(nodi); a exec-out screencap -p > /tmp/misura-barre-tastiera.png
    REN=$(echo "$N" | awk '$5=="Rename" { print $2, $4; exit }')
    BOT=$(echo "$N" | awk '{ if ($4-$2 < 2000 && $4>max) max=$4 } END { print max }')
    if [ -z "$TAS" ]; then echo "tastiera: non è aperta"; FAIL=1
    elif [ -z "$REN" ]; then echo "tastiera: da ${TAS} px · «Rename» non c'è sullo schermo"; FAIL=1
    else read R1 R2 <<<"$REN"
      echo "tastiera: comincia a ${TAS} px · «Rename» da ${R1} a ${R2} px → coperti $(( R2 <= TAS ? 0 : (R1 >= TAS ? R2 - R1 : R2 - TAS) )) px su $((R2 - R1)) · ultimo pezzo dell'app a ${BOT} px → scarto $((TAS - BOT)) px"
      [ "$R2" -le "$TAS" ] && [ "$BOT" -le "$TAS" ] || FAIL=1
    fi
  else echo "tastiera: nessuna scheda da tenere premuta"; FAIL=1; fi
  a shell input keyevent KEYCODE_BACK; sleep 0.8   # chiude la tastiera
  nodi | grep -q ' selected$' && a shell input keyevent KEYCODE_BACK   # esce dalla selezione
  sleep 0.8; tocca_testo "✕" >/dev/null; sleep 1
fi
# il visore: la prima scheda della stanza (il nome sta sotto l'anteprima)
R=$(nodi | awk '$2>600 && $5!="" && $5!~/^(To do|Done|All|Hidden)$/ && $5!~/Updated|Checking|Offline/ { print int(($1+$3)/2), $2-100; exit }')
if [ -n "$R" ]; then a shell input tap $R; sleep 6
  read SU GIU < <(barre)
  a exec-out screencap -p > /tmp/misura-barre-visore.png
  FOC=$(a shell dumpsys window | grep -m1 -o 'mCurrentFocus=[^ ]* [^ ]* [^}]*')
  echo "visore: ${FOC##*/} · barra di stato visibile fino a ${SU} px (0 = nascosta) · contenuto da 0 px → scarto $((0 - SU)) px"
  [ "$SU" -eq 0 ] || FAIL=1
  a shell input keyevent KEYCODE_BACK
else echo "nessuna scheda da aprire nella stanza"; FAIL=1; fi
[ $FAIL -eq 0 ] && echo "BARRE: VERDE" || { echo "BARRE: ROSSO"; exit 1; }
