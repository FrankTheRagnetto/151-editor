#!/usr/bin/env bash
# Runner unico di 151 Art: prove della logica sul PC + build + controllo permessi, a PEZZI con un nome (#fj9h).
#   bash tools/test.sh               tutti i pezzi (il giro intero: lo fa la notte, o chi tocca il cuore)
#   bash tools/test.sh --solo a,b    solo quei pezzi (li sceglie `node ~/Scripts/prove/prove.js --lancia` dai file toccati,
#                                    con la mappa tests/sezioni.json)
#   bash tools/test.sh --elenco      i nomi dei pezzi, uno per riga
# Ogni pezzo gira fino in fondo anche se un altro è rosso; ogni rosso dice «PROVA-ROSSA <pezzo>». Esce non-zero se uno fallisce.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="$HOME/jdk21" ANDROID_HOME="$HOME/Android/Sdk"
PEZZI="muri lunghi niente-di-suo colori-3d disegno telefono pc apk box"
if [ "${1:-}" = "--elenco" ]; then printf '%s\n' $PEZZI; exit 0; fi
SCELTI="$PEZZI"
if [ "${1:-}" = "--solo" ]; then
  SCELTI=$(echo "${2:-}" | tr ',' ' ')
  for p in $SCELTI; do case " $PEZZI " in *" $p "*) ;; *) echo "pezzo sconosciuto: $p (bash tools/test.sh --elenco)"; exit 2;; esac; done
elif [ -n "${1:-}" ]; then echo "uso: bash tools/test.sh [--solo a,b | --elenco]"; exit 2; fi

BOXF=app/src/main/java/com/the151universe/box/BoxFile.java
HEALTH=../151-health
HEALTH_BOXF=$HEALTH/android/app/src/main/java/com/the151universe/box/BoxFile.java
PCS=pc/src/main/kotlin/com/the151universe/art/pc
TC=app/src/main/java/com/the151universe/art/TascaCarica.kt
SALT=$(mktemp /tmp/editor-saltati-XXXXXXXX)   # le prove che non hanno provato niente: si dicono per nome e si contano, mai un verde muto
saltato() { echo "SALTATO: $1"; echo x >> "$SALT"; }
conti() { grep -ho 'tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*"\( errors="[0-9]*"\)\?' "$1"/*.xml | sed "s/^/$2/"; }

# --- muri: ogni pezzo nella sua casa, letti dal sorgente (mappa: docs/dove-sta-cosa.md). Secondi, non minuti: girano sempre.
pezzo_muri() {
  # La Box (#ta01): BoxFile.java è LO STESSO file di 151 Health, byte per byte. Si cambia in tutti e due o in nessuno.
  if [ -f "$HEALTH_BOXF" ]; then
    cmp "$BOXF" "$HEALTH_BOXF" || { echo "BoxFile.java DIVERSO da quello di 151 Health ($HEALTH_BOXF): copialo uguale in tutti e due"; exit 1; }
    echo "box: BoxFile.java identico a quello di 151 Health"
  elif [ -d "$HEALTH" ]; then
    echo "BoxFile.java MANCA in 151 Health ($HEALTH_BOXF) ma il repo c'è: il gemello è sparito o spostato"; exit 1
  else
    saltato "confronto di BoxFile.java (il repo 151-health non c'è accanto: $HEALTH)"
  fi
  # lo schermo (Casa, Stanza) disegna e basta: mai disco né Box mentre disegna (#fs18: la pagina si fermava fino a 5 s)
  D=$(grep -n -E 'readBytes|readText|listFiles|isDirectory|isFile|exists\(|lastModified|length\(\)|ProcessBuilder' $PCS/Casa.kt $PCS/Stanza.kt || true)
  [ -z "$D" ] || { echo "lo schermo tocca il disco mentre disegna (sposta in Indice/Anteprime, in sottofondo):"; echo "$D"; exit 1; }
  # il comando di DesignCraft: una casa sola (#7uzn)
  [ "$(grep -l 'designcraft-cli' $PCS/*.kt | tr '\n' ' ')" = "$PCS/Porta.kt " ] || { echo "designcraft-cli scritto fuori da Porta.kt (designcraftCli)"; exit 1; }
  # la tasca carica i video con una sessione sua: le regole SSH devono essere QUELLE di BoxFile.collega, riga per riga (#7uzn)
  diff <(grep -o 'setConfig("[^)]*)' $BOXF) <(grep -o 'setConfig("[^)]*)' $TC) >/dev/null \
    || { echo "TascaCarica.kt: regole SSH diverse da BoxFile.collega"; exit 1; }
  # …e la stessa riserva di porta (23 → 22): in 4G si guardava ma non si caricava (#n8h6)
  for F in TascaCarica BoxEditor; do grep -q 'ReteBox.riserva(c)' "$(dirname "$TC")/$F.kt" || { echo "$F.kt: senza la porta di riserva (ReteBox.riserva)"; exit 1; }; done
  # le finestre portano il vestito dell'app («Finestra»): AlertDialog.Builder lo perde in silenzio, grigie e quadrate (0.61-0.67, #n8h6)
  if grep -n '[^t]AlertDialog\.Builder' "$(dirname "$TC")"/*.kt; then echo "finestra senza il vestito dell'app: usa MaterialAlertDialogBuilder"; exit 1; fi
  # le barre del telefono (ora, gesti) non coprono nessuno schermo (#tb19): ogni Activity si scosta o le nasconde
  for A in app/src/main/java/com/the151universe/art/*Activity.kt; do
    grep -q -E 'setOnApplyWindowInsetsListener|hide\(WindowInsetsCompat\.Type\.systemBars\(\)\)' "$A" \
      || { echo "$A: le barre del telefono coprono lo schermo (scostati come TascaActivity.barre o nascondile)"; exit 1; }
  done
  # la casa del telefono sta in uno schermo (#vw18, S24 18/12: «the main screen is scrollable»): file a peso, niente liste che scorrono
  C=$(awk '/private fun casa\(\)/,/^    }$/' app/src/main/java/com/the151universe/art/TascaActivity.kt | grep -n -E 'RecyclerView|ScrollView' || true)
  [ -z "$C" ] || { echo "TascaActivity.casa: la casa scorre di nuovo (usa file a peso 1, non una lista):"; echo "$C"; exit 1; }
  echo "fondamenta: schermo senza disco, DesignCraft e regole SSH in una casa, barre del telefono mai sopra, casa senza scorrere"
  [ "$(grep -ho 'val DISEGNI = "[^"]*"' $PCS/Tasca.kt app/src/main/java/com/the151universe/art/TascaCarica.kt | sort -u | wc -l)" = 1 ] \
    || { echo "il segno dei disegni è diverso fra Tasca.kt (PC) e TascaCarica.kt (telefono)"; exit 1; }
  # Una consegna persa (app reinstallata: la chiave del Keystore va via) si richiede dal telefono: dalla 0.61 nessuno chiamava
  # BoxEditor.consegna e un telefono senza consegna restava «not connected» per sempre (A52s 20/12)
  grep -q 'BoxEditor.consegna(this)' app/src/main/java/com/the151universe/art/TascaActivity.kt \
    || { echo "nessuno chiede la consegna della Box dal telefono (BoxEditor.consegna): un telefono reinstallato non si ricollega più"; exit 1; }
  # Upload material (#up20): il segno del caricamento uguale su PC (Tasca.kt) e telefono (TascaCarica.kt), o il materiale finisce in Projects
  [ "$(grep -ho 'val MATERIALE = "[^"]*"' $PCS/Tasca.kt app/src/main/java/com/the151universe/art/TascaCarica.kt | sort -u | wc -l)" = 1 ] \
    && grep -q 'val MATERIALE = "' app/src/main/java/com/the151universe/art/TascaCarica.kt \
    || { echo "il segno del materiale è diverso (o manca) fra Tasca.kt (PC) e TascaCarica.kt (telefono)"; exit 1; }
  # …e il nome vero dentro la cartella unica del caricamento (#n8h6), o sulla Box finisce «Isola-1a2b3c4d»
  [ "$(grep -ho 'const val NOME = "[^"]*"' $PCS/Tasca.kt $TC | wc -l)" = 2 ] && [ "$(grep -ho 'const val NOME = "[^"]*"' $PCS/Tasca.kt $TC | sort -u | wc -l)" = 1 ] \
    || { echo "il segno col nome del caricamento è diverso (o manca) fra Tasca.kt (PC) e TascaCarica.kt (telefono)"; exit 1; }
  # I codici degli esiti (#n8h6): gli stessi sui due lati, o il telefono direbbe la frase sbagliata a una richiesta rifiutata
  esiti_di() { grep -ho 'const val ESITO_[A-Z_]* = "[^"]*"' "$1" | sort; }
  [ -n "$(esiti_di $PCS/Tasca.kt)" ] && diff <(esiti_di $PCS/Tasca.kt) <(esiti_di "$(dirname "$TC")/TascaDati.kt") \
    || { echo "i codici degli esiti sono diversi (o mancano) fra Tasca.kt (PC) e TascaDati.kt (telefono)"; exit 1; }
  # --- I muri, letti dal sorgente: una sola connessione http (la consegna), nel registro solo «consegnato», http in chiaro solo verso 127.0.0.1
  SRC=app/src/main/java/com/the151universe/art
  [ "$(grep -l 'openConnection\|java.net.Socket\|URL(' $SRC/*.kt | tr '\n' ' ')" = "$SRC/BoxEditor.kt " ] || { echo "rete aperta fuori da BoxEditor.kt"; exit 1; }
  [ "$(grep -o 'URL([^)]*)' $SRC/BoxEditor.kt)" = "URL(ReteBox.URL_CONSEGNA)" ] || { echo "BoxEditor apre un indirizzo che non è la consegna"; exit 1; }
  [ "$(grep -o 'Log\.[a-z](.*' $SRC/BoxEditor.kt)" = 'Log.i("151Box", "consegnato")' ] || { echo "BoxEditor scrive nel registro altro che «consegnato»"; exit 1; }
  grep -q 'if (!ReteBox.puo(c.host, c.porta)) throw IOException("SENZA_BOX")' $SRC/BoxEditor.kt || { echo "box() senza il muro ReteBox"; exit 1; }
  NSC=app/src/main/res/xml/network_security_config.xml
  grep -q '<base-config cleartextTrafficPermitted="false">' $NSC && [ "$(grep -c '<domain ' $NSC)" = 1 ] && grep -q '<domain includeSubdomains="false">127.0.0.1</domain>' $NSC \
    || { echo "network_security_config: http in chiaro oltre 127.0.0.1"; exit 1; }
  echo "box: muri a posto (rete solo in BoxEditor, solo la consegna in http, registro senza segreti)"
}

# --- niente-di-suo: nessun segreto nella storia, nessuna cosa di chi costruisce nei file (#66q5 riga 6). Secondi: gira sempre.
# --- lunghi: nessun file di codice sopra 1.500 righe (#66q5 riga 7): un file così si divide, non si allunga
pezzo_lunghi() {
  L=$(git ls-files '*.kt' '*.java' '*.py' '*.sh' '*.kts' | xargs wc -l | awk '$2 != "total" && $1 > 1500 { print $2 ": " $1 " righe" }')
  [ -z "$L" ] || { echo "file sopra 1.500 righe:"; echo "$L"; return 1; }
  echo "lunghi: nessun file di codice sopra 1.500 righe"
}
pezzo_niente-di-suo() {
  bash tools/niente-di-suo.sh
}

# --- colori-3d: la copia 3D della tasca ha i colori di Blender (#tv18). Senza Blender lo dice e si conta, non tace.
pezzo_colori-3d() {
  if command -v blender >/dev/null; then bash tools/prova-colori-3d.sh; else saltato "colori-3d (blender assente su questo PC)"; fi
}

# --- disegno: le copie b/n, grigio, sticker su fogli finti (#r2zh; mai disegni veri)
pezzo_disegno() {
  python3 tools/prova-disegno.py
}

# --- telefono: le prove JVM della tasca
pezzo_telefono() {
  ./gradlew --no-daemon -q testDebugUnitTest
  conti app/build/test-results/testDebugUnitTest "telefono: "
}

# --- pc: le prove della porta sul PC (tetto 10 minuti in pc/build.gradle.kts)
pezzo_pc() {
  ./gradlew --no-daemon -q :pc:test
  conti pc/build/test-results/test "pc: "
}

# --- apk: debug per le prove, release per chi la usa (stessa firma), e i permessi dei due
pezzo_apk() {
  # il lint di Android sulla release: un errore ferma il pezzo (#66q5 riga 7); gli avvisi stanno nel rapporto
  ./gradlew --no-daemon -q assembleDebug assembleRelease lintRelease
  grep -q '^0 errors' app/build/reports/lint-results-release.txt || { echo "lint di Android: errori"; tail -1 app/build/reports/lint-results-release.txt; return 1; }
  echo "lint di Android: $(tail -1 app/build/reports/lint-results-release.txt)"
  # la build-tools più alta che HA aapt2 (una cartella vuota, es. 36.1.0 del 25/12, non conta); senza, lo dice col suo nome
  AAPT=$(ls "$ANDROID_HOME"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -1)
  [ -x "$AAPT" ] || { echo "aapt2 non trovato in $ANDROID_HOME/build-tools"; return 1; }
  for APK in app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/release/app-release.apk; do
  DUMP=$("$AAPT" dump permissions "$APK") || { echo "aapt2 non legge $APK"; return 1; }
  PERM=$(printf '%s\n' "$DUMP" | grep uses-permission || true)
  # Solo la rete: la tasca parla con la Box consegnata e basta (gli editor e i loro permessi sono andati via con #fd18).
  ATTESI="uses-permission: name='android.permission.INTERNET'"
  if [ "$PERM" != "$ATTESI" ]; then echo "PERMESSI INATTESI in $APK:"; echo "$PERM"; exit 1; fi
  done
  echo "permessi: solo la rete, verso la Box consegnata"
}

# --- box: BoxFile contro un sshd usa-e-getta (ricetta di 151 Health): solo 127.0.0.1, porta del kernel, chiavi fatte adesso
pezzo_box() {
  JSCH=$(ls "$HOME"/.gradle/caches/modules-2/files-2.1/com.github.mwiede/jsch/0.2.21/*/jsch-0.2.21.jar | head -1)
  T=$(mktemp -d /tmp/editor-box-XXXXXXXX)
  SSHD_PID=""
  fine_box() { [ -n "$SSHD_PID" ] && kill -9 "$SSHD_PID" 2>/dev/null; rm -rf "$T"; }
  trap fine_box EXIT
  porta_libera() { python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1",0)); print(s.getsockname()[1]); s.close()'; }
  D="$T/sshd"; mkdir -p "$D"
  for n in host altro; do ssh-keygen -q -t ecdsa -b 521 -N '' -C box-finta -f "$D/$n"; done
  ssh-keygen -q -t ecdsa -b 256 -m PEM -N '' -C telefono-finto -f "$D/cli"
  cp "$D/cli.pub" "$D/authorized_keys"
  P=$(porta_libera); CHIUSA=$(porta_libera); U=$(id -un)
  cat > "$D/cfg" <<CFG
Port $P
ListenAddress 127.0.0.1
HostKey $D/host
PidFile $D/sshd.pid
AuthorizedKeysFile $D/authorized_keys
StrictModes no
UsePAM no
PasswordAuthentication no
KbdInteractiveAuthentication no
PubkeyAuthentication yes
AllowUsers $U
Subsystem sftp /usr/lib/ssh/sftp-server
LogLevel ERROR
KexAlgorithms +diffie-hellman-group-exchange-sha256,diffie-hellman-group16-sha512,diffie-hellman-group18-sha512
CFG
  /usr/bin/sshd -D -e -f "$D/cfg" 2>"$D/err" & SSHD_PID=$!
  for _ in $(seq 100); do (exec 3<>/dev/tcp/127.0.0.1/"$P") 2>/dev/null && break; sleep 0.05; done
  (exec 3<>/dev/tcp/127.0.0.1/"$P") 2>/dev/null || { echo "l'sshd usa-e-getta non si accende:"; tail -5 "$D/err"; exit 1; }
  riga() { echo "[127.0.0.1]:$P $(cut -d' ' -f1,2 "$D/$1")"; }
  riga host.pub > "$D/known"; riga altro.pub > "$D/sbagliato"
  mkdir -p "$T/classi"
  "$JAVA_HOME/bin/javac" -Xlint:-options --release 11 -d "$T/classi" -cp "$JSCH" "$BOXF" tools/BoxProva.java
  OUT=$("$JAVA_HOME/bin/java" -cp "$JSCH:$T/classi" BoxProva "$P" "$CHIUSA" "$U" "$D/cli" "$D/known" "$D/sbagliato" "$T/box" || true)
  echo "$OUT"
  echo "$OUT" | grep -q '^TUTTO VERDE$' || { echo "LA BOX NON PASSA"; exit 1; }
}

ROSSI=""
for p in $SCELTI; do
  # in una shell a parte: un `exit 1` ferma il pezzo, non il giro
  # MAI dentro un `if`: lì bash spegne `set -e` anche nella shell a parte, e un Gradle morto a metà pezzo dava verde sui risultati vecchi
  set +e; ( set -euo pipefail; "pezzo_$p" ); RC=$?; set -e
  if [ "$RC" -ne 0 ]; then echo "PROVA-ROSSA $p"; ROSSI="$ROSSI $p"; fi
done
SALTATI=$(wc -l < "$SALT"); rm -f "$SALT"
if [ -n "$ROSSI" ]; then echo "ROSSO:$ROSSI · pezzi girati: $SCELTI"; exit 1; fi
if [ "$SCELTI" = "$PEZZI" ]; then echo "TUTTO OK · saltati: $SALTATI (le righe SALTATO sopra)"
else echo "OK MIRATO · pezzi: $SCELTI · saltati: $SALTATI · l'intera: bash tools/test.sh"; fi
