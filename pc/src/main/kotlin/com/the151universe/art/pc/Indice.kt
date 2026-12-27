package com.the151universe.art.pc

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private fun xdg(nome: String, riserva: String) = File(System.getenv(nome)?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + riserva))
fun cartellaConfig() = File(xdg("XDG_CONFIG_HOME", "/.config"), "151-editor").apply { mkdirs() }
fun cartellaCache() = File(xdg("XDG_CACHE_HOME", "/.cache"), "151-editor").apply { mkdirs() }

/** JSON scritto atomico: temporaneo accanto col PID nel nome, poi replace. */
fun scriviAtomico(f: File, testo: String) {
    f.parentFile?.mkdirs()
    val t = File(f.parentFile, ".${f.name}.${ProcessHandle.current().pid()}.tmp")
    t.writeText(testo)
    try { Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
    catch (e: java.nio.file.AtomicMoveNotSupportedException) { Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING) }
}

/** La cartella dei progetti scelta dall'utente (nessuna cartella cucita nel codice). */
object Impostazioni {
    private val f get() = File(cartellaConfig(), "porta.json")
    /** La cartella scelta, anche se adesso non si raggiunge (Box non montata). Null = mai scelta: il primo giorno. */
    fun scelta(): File? = runCatching { JSONObject(f.readText()).optString("cartella") }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File)
    /** Come [scelta], ma solo se si raggiunge: per il timer, non raggiungibile = niente da fare. */
    fun cartella(): File? = scelta()?.takeIf { it.isDirectory }
    fun scegli(c: File) = scriviAtomico(f, (runCatching { JSONObject(f.readText()) }.getOrNull() ?: JSONObject()).put("cartella", c.absolutePath).toString(2))
    /** La cartella della tasca del telefono (#ph18) sulla Box: quella che la chiave del telefono vede. Assente = niente tasca. */
    fun tasca(): File? = runCatching { JSONObject(f.readText()).optString("tasca") }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.parentFile?.isDirectory == true }?.apply { mkdirs() }
    /** La cartella Material della Box (#up20): `materiale` in porta.json, altrimenti «Material» accanto alla cartella dei
     *  progetti se c'è (la Box: Projects e Material fratelli). Null = i caricamenti vanno dove andavano prima. */
    fun materiale(radice: File): File? = runCatching { JSONObject(f.readText()).optString("materiale") }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File)
        ?.takeIf(::cartellaOMuta) ?: radice.absoluteFile.parentFile?.let { File(it, "Material") }?.takeIf(::cartellaOMuta)
    /** Una cartella, o qualcosa che adesso non risponde: Material muta un attimo non è «assente», o i caricamenti andrebbero in Projects. */
    private fun cartellaOMuta(f: File) = f.isDirectory || (!Files.exists(f.toPath()) && !Files.notExists(f.toPath()))
    /** Altre cartelle dove cercare i progetti a cartella (Godot) E i file (.fcproj, .psd, .blend…) fuori dalla cartella dei progetti: scelte dall'utente (#gd18, #r9zr). */
    fun altre(): List<File> = runCatching { JSONObject(f.readText()).optJSONArray("altre") }.getOrNull()
        ?.let { a -> (0 until a.length()).map { File(a.getString(it)) } }?.filter { it.isDirectory } ?: emptyList()
    fun aggiungiAltra(c: File) {
        val j = runCatching { JSONObject(f.readText()) }.getOrNull() ?: JSONObject()
        val a = j.optJSONArray("altre") ?: JSONArray()
        if ((0 until a.length()).none { a.getString(it) == c.absolutePath }) a.put(c.absolutePath)
        scriviAtomico(f, j.put("altre", a).toString(2))
    }
}

/** Completati e cartelle nascoste: nella cartella dei progetti (.151-editor.json), così li vedono tutti gli apparecchi.
 *  Stato di Compose: chi li mostra si ridisegna da solo quando cambiano, da qualunque filo.
 *  Le scritture lanciano se la Box non risponde: file e valori restano quelli di prima (mai un «non letto» preso per vuoto). */
class Segni(private val radice: File) {
    private val f = File(radice, ".151-editor.json")
    var completati: Set<String> by mutableStateOf(emptySet()); private set
    var nascoste: Set<String> by mutableStateOf(emptySet()); private set
    init { runCatching { carica() } }
    fun leggi() = Lucchetto.con { carica() }
    /** Assente = vuoto, ma solo se la cartella dei progetti c'è; illeggibile o rotto = lancia, e i valori restano gli ultimi buoni. */
    private fun carica() {
        val j = try { JSONObject(Files.readString(f.toPath())) }
            catch (e: java.nio.file.NoSuchFileException) { if (!radice.isDirectory) throw e; JSONObject() }
        val c = j.insieme("completati"); val n = j.insieme("nascoste")
        completati = c; nascoste = n
    }
    private fun JSONObject.insieme(k: String): Set<String> = if (!has(k)) emptySet() else getJSONArray(k).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
    /** Rilegge, cambia, scrive; i valori in memoria cambiano solo a scrittura riuscita. Niente di nuovo = niente scrittura. */
    private fun cambia(c: (Set<String>) -> Set<String> = { it }, n: (Set<String>) -> Set<String> = { it }) = Lucchetto.con {
        carica()
        val completi = c(completati); val nascosti = n(nascoste)
        if (completi != completati || nascosti != nascoste) {
            scriviAtomico(f, JSONObject().put("completati", JSONArray(completi.sorted())).put("nascoste", JSONArray(nascosti.sorted())).toString(2))
            completati = completi; nascoste = nascosti
        }
    }
    fun relativo(p: String) = File(p).relativeTo(radice).path
    fun completato(p: String) = relativo(p) in completati
    fun segnaCompletato(p: String, si: Boolean) = cambia(c = { if (si) it + relativo(p) else it - relativo(p) })
    /** Il ✓ di [da] passa ad [a], in una scrittura sola; se non c'era non si tocca niente. */
    fun passa(da: String, a: String) = cambia(c = { if (relativo(da) in it) it - relativo(da) + relativo(a) else it })
    /** Una cartella (relativa alla radice) nascosta: nasconde anche tutto quello che c'è sotto. */
    fun nascosto(p: String) = relativo(p).let { r -> nascoste.any { r == it || r.startsWith("$it/") } }
    fun nascondi(cartella: String, si: Boolean) = cambia(n = { if (si) it + cartella else it - cartella })
}

/** Una lettura+scrittura dei segni per volta, fra i fili dell'Editor e il timer (`pc --tasca`, un altro processo), o l'ultimo
 *  che scrive cancella il ✓ dell'altro. Il file del lucchetto sta sul disco del PC: sulla Box non terrebbe. */
private object Lucchetto {
    @Synchronized fun <T> con(fai: () -> T): T =
        java.io.RandomAccessFile(File(cartellaCache(), "segni.lock"), "rw").channel.use { ch -> ch.lock().use { fai() } }
}

const val BOX_MUTA = "The Box didn't answer: nothing changed"
const val BOX_NON_APRE = "The Box didn't answer: nothing opened"

/** Un gesto che scrive sulla Box, fuori dal disegno (una Box lenta fermava la finestra). Il gesto torna cosa dire (null = niente);
 *  se lancia, lo si dice. La riga dei messaggi parla sempre dell'ultimo gesto. */
fun sullaBox(avvisa: (String?) -> Unit, gesto: () -> String?): Thread =
    kotlin.concurrent.thread(isDaemon = true) { avvisa(runCatching(gesto).getOrElse { BOX_MUTA }) }

/** Un giro per volta. Chi chiede mentre uno corre ne avrà un altro alla fine (uno solo, per quante siano le richieste); con
 *  [accoda] falso (l'orologio) quello che corre basta. Un giro che lancia non blocca i prossimi. */
class UnoPerVolta(private val lavoro: () -> Unit) {
    private var corre = false; private var ancora = false
    @Synchronized private fun parte(accoda: Boolean): Boolean { if (corre) { ancora = ancora || accoda; return false }; corre = true; return true }
    @Synchronized private fun siRipete(): Boolean { corre = ancora; ancora = false; return corre }
    fun chiedi(accoda: Boolean = true) {
        if (parte(accoda)) kotlin.concurrent.thread(isDaemon = true) { do runCatching(lavoro).onFailure { it.printStackTrace() } while (siRipete()) }
    }
}

/** L'elenco dei progetti: la Box è lenta da leggere (minuti), quindi si mostra quello salvato e si rilegge in sottofondo. */
class Indice(private val radice: File) {
    private val f = File(cartellaCache(), "indice-" + hash(radice.absolutePath) + ".json")
    fun salvato(): List<Voce>? = runCatching {
        val a = JSONArray(f.readText()); (0 until a.length()).map { a.getJSONObject(it).let { o -> Voce(o.getString("p"), o.getLong("m"), o.getLong("d"), nome = o.optString("n").ifEmpty { null }, versione = o.optString("v").ifEmpty { null }) } }
    }.getOrNull()
    /** Cartelle che l'ultimo giro non è riuscito a leggere (i loro progetti sono quelli di prima). */
    @Volatile var nonLette = 0; private set
    fun quando(): Long = if (f.exists()) f.lastModified() else 0L
    private fun scrivi(voci: List<Voce>) = scriviAtomico(f, JSONArray(voci.map { JSONObject().put("p", it.percorso).put("m", it.modificato).put("d", it.dimensione).apply { it.nome?.let { n -> put("n", n) }; it.versione?.let { v -> put("v", v) } } }).toString())

    /** Percorsi andati nel cestino che un giro partito prima potrebbe ancora riportare; stato di Compose, le schede spariscono subito. */
    var tolti: Set<String> by mutableStateOf(emptySet()); private set
    fun senzaTolti(voci: List<Voce>) = tolti.let { t -> voci.filter { v -> t.none { v.percorso == it || v.percorso.startsWith("$it/") } } }
    /** [b] è nel cestino: via dalle schede e dall'elenco salvato, che resta vecchio quanto era (non è una rilettura). */
    @Synchronized fun togli(b: File) {
        tolti = tolti + b.absolutePath
        val letto = quando(); salvato()?.let { scrivi(senzaTolti(it)); f.setLastModified(letto) }
    }
    /** Un giro partito DOPO questi cestini è arrivato sullo schermo: non servono più (un file ripristinato deve tornare). */
    @Synchronized fun dimentica(visti: Set<String>) { tolti = tolti - visti }

    /** Rilegge la cartella. Salta cartelle che iniziano col punto e quelle nascoste; [trovato] a ogni file (per il «cerco… N»).
     *  16 cartelle lette insieme: la Box risponde una cartella per volta e in fila ci metteva più di 10 minuti (PC di sviluppo, 18/12).
     *  [altre]: cartelle fuori (Impostazioni.altre) dove si cercano i progetti a cartella E i file, fino a 3 livelli sotto (#gd18, #r9zr).
     *  [materiale]: i caricamenti si leggono come Projects: il .pcraft salvato accanto a un disegno caricato è un progetto. */
    fun rileggi(nascoste: Set<String>, ferma: () -> Boolean = { false }, trovato: (Int) -> Unit = {}, altre: List<File> = emptyList(),
                materiale: File? = Impostazioni.materiale(radice)): List<Voce>? {
        val out = java.util.concurrent.ConcurrentLinkedQueue<Voce>(); val n = java.util.concurrent.atomic.AtomicInteger()
        val falliti = java.util.concurrent.ConcurrentLinkedQueue<String>()
        /** [fuori] = una delle [altre]: progetti a cartella e file come dentro, senza nascoste; [livello] dice quanto si scende. */
        class Giro(val d: File, val fuori: Boolean = false, val livello: Int = 0) : java.util.concurrent.RecursiveAction() {
            override fun compute() {
                if (ferma()) return
                val sotto = ArrayList<Giro>()
                // la Box a volte cade a metà (SSH i/o timeout, PC di sviluppo, 18/12): una cartella che non si legge NON è vuota
                val figli = (1..3).firstNotNullOfOrNull { t -> leggiCartella(d) ?: run { Thread.sleep(500L * t); null } }
                    ?: run { if (!fuori) falliti += d.absolutePath; return }
                // un progetto a cartella (Godot, #gd18): la cartella intera è UN progetto, dentro non si scende
                for (p in PROGRAMMI) {
                    val f = p.file?.let { nome -> figli.firstOrNull { it.name == nome && it.isFile } } ?: continue
                    val testo = runCatching { f.readText() }.getOrNull() ?: ""   // una lettura sola: la Box è lenta
                    out += Voce(f.absolutePath, f.lastModified(), f.length(), nome = nomeDelProgetto(testo), versione = versioneDelProgetto(testo)); trovato(n.incrementAndGet()); return
                }
                // una cartella di codice (le copie dei repo…): i suoi file sono prove e risorse, non progetti
                if (d != radice && figli.any { it.name in CODICE }) return
                if (fuori && livello >= 3) return
                for (c in figli) {
                    if (c.name.startsWith(".") || c.name == "node_modules" || c.name == "__pycache__") continue
                    if (c.isDirectory) { if (fuori || c.relativeTo(radice).path !in nascoste) sotto += Giro(c, fuori, livello + 1) }
                    else if (programmaDi(c.name) != null) { out += Voce(c.absolutePath, c.lastModified(), c.length()); trovato(n.incrementAndGet()) }
                }
                invokeAll(sotto)
            }
        }
        val pool = java.util.concurrent.ForkJoinPool(16)
        val nostre = listOf(radice) + listOfNotNull(caricamenti(materiale)?.takeUnless { Files.notExists(it.toPath()) })
        try { for (n in nostre) pool.invoke(Giro(n)); for (a in altre) if (!ferma()) pool.invoke(Giro(a, fuori = true)) } finally { pool.shutdown() }
        if (ferma()) return null
        // di una cartella che non si è letta si tengono i progetti dell'ultima volta
        val prima = if (falliti.isEmpty()) emptyList() else salvato() ?: emptyList()
        val tenuti = prima.filter { v -> falliti.any { v.percorso.startsWith("$it/") } }
        nonLette = falliti.size
        val trovate = unaVolta((out + tenuti).distinctBy { it.percorso }, radice).sortedBy { it.percorso }
        return synchronized(this) { senzaTolti(trovate).also(::scrivi) }
    }
}

/** Lo stesso progetto a cartella in due posti (stesso nome: un gioco del PC e la sua copia notturna sulla Box, #gd18):
 *  resta quello fuori dalla cartella dei progetti, l'originale; la copia la riscrive la notte e chi la cambiasse perderebbe il lavoro. */
fun unaVolta(voci: List<Voce>, radice: File): List<Voce> {
    val fuori = voci.filter { it.nome != null && programmaDi(it.percorso)?.file != null && !it.percorso.startsWith(radice.absolutePath + "/") }
        .map { programmaDi(it.percorso) to it.nome }.toSet()
    return voci.filter { v -> v.nome == null || !v.percorso.startsWith(radice.absolutePath + "/") || (programmaDi(v.percorso) to v.nome) !in fuori }
}

/** Le schede da mostrare: clip, indice, disegni, ognuna una volta. Nascosta = nascosta per tutte, come nel giro per il telefono. */
fun visibili(clip: List<Voce>, voci: List<Voce>, carta: List<Voce>, segni: Segni): List<Voce> =
    ((clip + voci).distinctBy { it.percorso } + carta).filter { !segni.nascosto(it.percorso) }

/** Le cartelle da cui si può cestinare, dal PC e dal telefono: Projects e i caricamenti in Material (#up20). */
fun cartelleNostre(radice: File, materiale: File?): List<File> = listOf(radice) + listOfNotNull(caricamenti(materiale))
/** [f] sta sotto una di [cartelle]? Solo confronto di percorsi, mai disco: chi teme «..» o link passa percorsi canonici. */
fun sotto(f: File, cartelle: List<File>): Boolean = cartelle.any { f.absolutePath.startsWith(it.absolutePath + "/") }

/** Il nome che un progetto Godot si dà (`config/name="…"` nel testo di project.godot); null se non c'è. */
fun nomeDelProgetto(testo: String): String? =
    testo.lineSequence().firstOrNull { it.startsWith("config/name=") }?.substringAfter('=')?.trim()?.removeSurrounding("\"")?.ifBlank { null }

/** Con quale Godot è fatto (#gz18): il primo elemento «N.N» di `config/features=PackedStringArray("4.7", "GL Compatibility")`; null se non c'è. */
fun versioneDelProgetto(testo: String): String? =
    testo.lineSequence().firstOrNull { it.startsWith("config/features=") }
        ?.let { r -> Regex("\"([^\"]*)\"").findAll(r).map { it.groupValues[1] }.firstOrNull { Regex("""\d+\.\d+""").matches(it) } }

/** I file che dicono «qui c'è codice»: la cartella intera resta fuori dalla porta (18/12: «so much stuff that I actually didn't make»). */
val CODICE = setOf(".gitignore", "package.json", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts",
    "Cargo.toml", "pyproject.toml", "CMakeLists.txt", "go.mod", "project.godot")

/** Il contenuto di una cartella, o null se non si è potuta leggere (diverso da vuota). */
var leggiCartella: (File) -> Array<File>? = { it.listFiles() }

/** C'è? «Non risponde» non è un «no»: lancia. */
fun esiste(f: File): Boolean =
    try { Files.readAttributes(f.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java); true } catch (e: java.nio.file.NoSuchFileException) { false }

/** I figli di [d], nessuno se [d] non c'è; se c'è ma non si legge (la Box è caduta) lancia: mai presa per vuota. */
fun figliDi(d: File): List<File> = leggiCartella(d)?.toList() ?: if (esiste(d)) throw java.io.IOException("${d.path} cannot be read right now") else emptyList()

/** Il file si legge adesso? Distingue «questo file non si può fare» (per sempre) da «la Box non risponde» (si riprova). */
fun siLegge(f: File): Boolean = runCatching { f.inputStream().use { it.read() } }.isSuccess
/** Come sopra per ciò da cui nasce l'immagine di una voce: la prima clip di una cartella, la copia pulita di un disegno, il file. */
fun siLegge(v: Voce): Boolean = if (!v.cartella) siLegge(File(sorgente(v)))
    else leggiCartella(File(v.percorso))?.let { figli -> clipDi(figli).firstOrNull()?.let { siLegge(File(it)) } ?: true } ?: false

/** «Move to Trash» di una scheda: [rimosso] solo se nel cestino c'è andata davvero. Torna cosa dire. */
fun cestinaVoce(v: Voce, cosa: File, radice: File, rimosso: (File) -> Unit): String {
    (if (v.disegno) cestinaDisegno(cosa, radice) else cestina(cosa, radice))?.let { return it }
    rimosso(cosa)
    return "“${if (v.disegno) nomeDi(v) else cosa.name}” moved to the Trash"
}

/** Butta nel cestino, mai cancellato: se sopra la cartella dei progetti c'è il cestino della Box (`.trash`, lo stesso di
 *  151 Storage: `<id>/<nome>` + `<id>/meta.json`, si ripristina da lì e si svuota da solo dopo 30 giorni) va lì;
 *  altrimenti nel Cestino del PC (`gio trash`). Prima la scheda (il testimone), poi lo spostamento. Null = fatto. */
fun cestina(f: File, radice: File): String? {
    var a: File? = radice.absoluteFile
    while (a != null && !File(a, ".trash").isDirectory) a = a.parentFile
    if (a == null) {
        val p = runCatching { ProcessBuilder("gio", "trash", f.absolutePath).redirectErrorStream(true).start() }.getOrNull() ?: return "Trash not available"
        return if (p.waitFor() == 0 && !f.exists()) null else "Could not move ${f.name} to the Trash"
    }
    val id = java.lang.Long.toString(System.currentTimeMillis(), 36) + "-" + (1..6).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")
    val dir = File(a, ".trash/$id")
    if (!dir.mkdirs()) return "Could not open the Trash"
    val meta = JSONObject().put("id", id).put("name", f.name).put("origRel", f.absoluteFile.relativeTo(a).path)
        .put("type", if (f.isDirectory) "directory" else "file").put("size", if (f.isDirectory) 0 else f.length())
        .put("deletedAt", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.ROOT).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date()))
    return try {
        scriviAtomico(File(dir, "meta.json"), meta.toString())
        Files.move(f.toPath(), File(dir, f.name).toPath()); null
    } catch (e: Exception) { File(dir, "meta.json").delete(); dir.delete(); "Could not move ${f.name} to the Trash: ${e.message}" }
}
