#!/usr/bin/env bash
# Runner unico di 151 Editor: prove della logica sul PC + build + controllo permessi.
# Esce non-zero se una cosa fallisce.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${JAVA_HOME:?set JAVA_HOME to a JDK 21}" "${ANDROID_HOME:?set ANDROID_HOME to your Android SDK}"

BOXF=app/src/main/java/com/the151universe/box/BoxFile.java
SALTATI=0   # le prove che non hanno provato niente: si dicono per nome e si contano, mai un verde muto

# --- Le fondamenta: ogni pezzo nella sua casa, muri letti dal sorgente
PCS=pc/src/main/kotlin/com/the151universe/art/pc
# lo schermo (Casa, Stanza) disegna e basta: mai disco né Box mentre disegna (la pagina si fermava fino a 5 s)
D=$(grep -n -E 'readBytes|readText|listFiles|isDirectory|isFile|exists\(|lastModified|length\(\)|ProcessBuilder' $PCS/Casa.kt $PCS/Stanza.kt || true)
[ -z "$D" ] || { echo "lo schermo tocca il disco mentre disegna (sposta in Indice/Anteprime, in sottofondo):"; echo "$D"; exit 1; }
# il comando di DesignCraft: una casa sola
[ "$(grep -l 'designcraft-cli' $PCS/*.kt | tr '\n' ' ')" = "$PCS/Porta.kt " ] || { echo "designcraft-cli scritto fuori da Porta.kt (designcraftCli)"; exit 1; }
# la tasca carica i video con una sessione sua: le regole SSH devono essere QUELLE di BoxFile.collega, riga per riga
TC=app/src/main/java/com/the151universe/art/TascaCarica.kt
diff <(grep -o 'setConfig("[^)]*)' $BOXF) <(grep -o 'setConfig("[^)]*)' $TC) >/dev/null \
  || { echo "TascaCarica.kt: regole SSH diverse da BoxFile.collega"; exit 1; }
# le barre del telefono (ora, gesti) non coprono nessuno schermo: ogni Activity si scosta o le nasconde
for A in app/src/main/java/com/the151universe/art/*Activity.kt; do
  grep -q -E 'setOnApplyWindowInsetsListener|hide\(WindowInsetsCompat\.Type\.systemBars\(\)\)' "$A" \
    || { echo "$A: le barre del telefono coprono lo schermo (scostati come TascaActivity.barre o nascondile)"; exit 1; }
done
# la casa del telefono sta in uno schermo: file a peso, niente liste che scorrono
C=$(awk '/private fun casa\(\)/,/^    }$/' app/src/main/java/com/the151universe/art/TascaActivity.kt | grep -n -E 'RecyclerView|ScrollView' || true)
[ -z "$C" ] || { echo "TascaActivity.casa: la casa scorre di nuovo (usa file a peso 1, non una lista):"; echo "$C"; exit 1; }
echo "fondamenta: schermo senza disco, DesignCraft e regole SSH in una casa, barre del telefono mai sopra, casa senza scorrere"
# Tasca lato PC: la copia 3D ha i colori di Blender, niente blocchi bianchi. Senza Blender lo dice, non tace.
if command -v blender >/dev/null; then bash tools/prova-colori-3d.sh; else echo "colori-3d: SALTATA, blender assente su questo PC"; fi
# Debug: per le prove. Release: quello da installare (molto più veloce). Stessa firma: si installano uno sull'altro.
./gradlew --no-daemon -q testDebugUnitTest assembleDebug assembleRelease :pc:test
grep -ho 'tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*"' pc/build/test-results/test/*.xml | sed "s/^/pc: /"
R=app/build/test-results/testDebugUnitTest
grep -ho 'tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*" errors="[0-9]*"' "$R"/*.xml
AAPT=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)aapt2
for APK in app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/release/app-release*.apk; do
PERM=$("$AAPT" dump permissions "$APK" | grep uses-permission || true)
# Solo la rete: la tasca parla con la Box consegnata e basta (gli editor e i loro permessi sono andati via con).
ATTESI="uses-permission: name='android.permission.INTERNET'"
if [ "$PERM" != "$ATTESI" ]; then echo "PERMESSI INATTESI in $APK:"; echo "$PERM"; exit 1; fi
done
echo "permessi: solo la rete, verso la Box consegnata"

# --- La Box: BoxFile contro un sshd usa-e-getta (tools/BoxProva.java):
# solo 127.0.0.1, porta data dal kernel, chiavi fatte adesso, tutto in una cartella che sparisce.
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
echo "TUTTO OK · saltati: $SALTATI (le righe SALTATO sopra)"
