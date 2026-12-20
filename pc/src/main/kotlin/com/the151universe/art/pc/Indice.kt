package com.the151universe.art.pc

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest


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
    fun cartella(): File? = runCatching { JSONObject(f.readText()).optString("cartella") }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isDirectory }
    fun scegli(c: File) = scriviAtomico(f, (runCatching { JSONObject(f.readText()) }.getOrNull() ?: JSONObject()).put("cartella", c.absolutePath).toString(2))
    /** La cartella della tasca del telefono sulla Box: quella che la chiave del telefono vede. Assente = niente tasca. */
    fun tasca(): File? = runCatching { JSONObject(f.readText()).optString("tasca") }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.parentFile?.isDirectory == true }?.apply { mkdirs() }
    /** Altre cartelle dove cercare i progetti a cartella (Godot) E i file (.fcproj, .psd, .blend…) fuori dalla cartella dei progetti: scelte dall'utente. */
    fun altre(): List<File> = runCatching { JSONObject(f.readText()).optJSONArray("altre") }.getOrNull()
        ?.let { a -> (0 until a.length()).map { File(a.getString(it)) } }?.filter { it.isDirectory } ?: emptyList()
    fun aggiungiAltra(c: File) {
        val j = runCatching { JSONObject(f.readText()) }.getOrNull() ?: JSONObject()
        val a = j.optJSONArray("altre") ?: JSONArray()
        if ((0 until a.length()).none { a.getString(it) == c.absolutePath }) a.put(c.absolutePath)
        scriviAtomico(f, j.put("altre", a).toString(2))
    }
}

/** Completati e cartelle nascoste: nella cartella dei progetti (.151-editor.json), così li vedono tutti gli apparecchi. */
class Segni(private val radice: File) {
    private val f = File(radice, ".151-editor.json")
    var completati: Set<String> = emptySet(); private set
    var nascoste: Set<String> = emptySet(); private set
    init { leggi() }
    fun leggi() {
        val j = runCatching { JSONObject(f.readText()) }.getOrNull() ?: JSONObject()
        completati = j.optJSONArray("completati").insieme(); nascoste = j.optJSONArray("nascoste").insieme()
    }
    private fun JSONArray?.insieme(): Set<String> = if (this == null) emptySet() else (0 until length()).map { getString(it) }.toSet()
    private fun salva() = scriviAtomico(f, JSONObject().put("completati", JSONArray(completati.sorted())).put("nascoste", JSONArray(nascoste.sorted())).toString(2))
    fun relativo(p: String) = File(p).relativeTo(radice).path
    fun completato(p: String) = relativo(p) in completati
    fun segnaCompletato(p: String, si: Boolean) { leggi(); completati = if (si) completati + relativo(p) else completati - relativo(p); salva() }
    /** Una cartella (relativa alla radice) nascosta: nasconde anche tutto quello che c'è sotto. */
    fun nascosto(p: String) = relativo(p).let { r -> nascoste.any { r == it || r.startsWith("$it/") } }
    fun nascondi(cartella: String, si: Boolean) { leggi(); nascoste = if (si) nascoste + cartella else nascoste - cartella; salva() }
}

/** L'elenco dei progetti: la Box è lenta da leggere (minuti), quindi si mostra quello salvato e si rilegge in sottofondo. */
class Indice(private val radice: File) {
    private val f = File(cartellaCache(), "indice-" + hash(radice.absolutePath) + ".json")
    fun salvato(): List<Voce>? = runCatching {
        val a = JSONArray(f.readText()); (0 until a.length()).map { a.getJSONObject(it).let { o -> Voce(o.getString("p"), o.getLong("m"), o.getLong("d"), nome = o.optString("n").ifEmpty { null }) } }
    }.getOrNull()
    /** Cartelle che l'ultimo giro non è riuscito a leggere (i loro progetti sono quelli di prima). */
    @Volatile var nonLette = 0; private set
    fun quando(): Long = if (f.exists()) f.lastModified() else 0L

    /** Rilegge la cartella. Salta cartelle che iniziano col punto e quelle nascoste; [trovato] a ogni file (per il «cerco… N»).
     *  16 cartelle lette insieme: la Box risponde una cartella per volta e in fila ci metteva più di 10 minuti.
     *  [altre]: cartelle fuori (Impostazioni.altre) dove si cercano i progetti a cartella E i file, fino a 3 livelli sotto. */
    fun rileggi(nascoste: Set<String>, ferma: () -> Boolean = { false }, trovato: (Int) -> Unit = {}, altre: List<File> = emptyList()): List<Voce>? {
        val out = java.util.concurrent.ConcurrentLinkedQueue<Voce>(); val n = java.util.concurrent.atomic.AtomicInteger()
        val falliti = java.util.concurrent.ConcurrentLinkedQueue<String>()
        /** [fuori] = una delle [altre]: progetti a cartella e file come dentro, senza nascoste; [livello] dice quanto si scende. */
        class Giro(val d: File, val fuori: Boolean = false, val livello: Int = 0) : java.util.concurrent.RecursiveAction() {
            override fun compute() {
                if (ferma()) return
                val sotto = ArrayList<Giro>()
                // la Box a volte cade a metà (SSH i/o timeout): una cartella che non si legge NON è vuota
                val figli = (1..3).firstNotNullOfOrNull { t -> leggiCartella(d) ?: run { Thread.sleep(500L * t); null } }
                    ?: run { if (!fuori) falliti += d.absolutePath; return }
                // un progetto a cartella (Godot): la cartella intera è UN progetto, dentro non si scende
                for (p in PROGRAMMI) {
                    val f = p.file?.let { nome -> figli.firstOrNull { it.name == nome && it.isFile } } ?: continue
                    out += Voce(f.absolutePath, f.lastModified(), f.length(), nome = nomeDelProgetto(f)); trovato(n.incrementAndGet()); return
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
        try { pool.invoke(Giro(radice)); for (a in altre) if (!ferma()) pool.invoke(Giro(a, fuori = true)) } finally { pool.shutdown() }
        if (ferma()) return null
        // di una cartella che non si è letta si tengono i progetti dell'ultima volta
        val prima = if (falliti.isEmpty()) emptyList() else salvato() ?: emptyList()
        val tenuti = prima.filter { v -> falliti.any { v.percorso.startsWith("$it/") } }
        nonLette = falliti.size
        val lista = unaVolta((out + tenuti).distinctBy { it.percorso }, radice).sortedBy { it.percorso }
        scriviAtomico(f, JSONArray(lista.map { JSONObject().put("p", it.percorso).put("m", it.modificato).put("d", it.dimensione).apply { it.nome?.let { n -> put("n", n) } } }).toString())
        return lista
    }
}

/** Lo stesso progetto a cartella in due posti (stesso nome: un gioco del PC e la sua copia notturna sulla Box):
 *  resta quello fuori dalla cartella dei progetti, l'originale; la copia la riscrive la notte e chi la cambiasse perderebbe il lavoro. */
fun unaVolta(voci: List<Voce>, radice: File): List<Voce> {
    val fuori = voci.filter { it.nome != null && programmaDi(it.percorso)?.file != null && !it.percorso.startsWith(radice.absolutePath + "/") }
        .map { programmaDi(it.percorso) to it.nome }.toSet()
    return voci.filter { v -> v.nome == null || !v.percorso.startsWith(radice.absolutePath + "/") || (programmaDi(v.percorso) to v.nome) !in fuori }
}

/** Il nome che un progetto Godot si dà (`config/name="…"` in project.godot); null se non c'è. */
fun nomeDelProgetto(f: File): String? = runCatching {
    f.useLines { r -> r.firstOrNull { it.startsWith("config/name=") } }?.substringAfter('=')?.trim()?.removeSurrounding("\"")?.ifBlank { null }
}.getOrNull()

/** I file che dicono «qui c'è codice»: la cartella intera resta fuori dalla porta. */
val CODICE = setOf(".gitignore", "package.json", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts",
    "Cargo.toml", "pyproject.toml", "CMakeLists.txt", "go.mod", "project.godot")

/** Il contenuto di una cartella, o null se non si è potuta leggere (diverso da vuota). */
var leggiCartella: (File) -> Array<File>? = { it.listFiles() }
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
