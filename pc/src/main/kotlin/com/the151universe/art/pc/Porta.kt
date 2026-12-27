package com.the151universe.art.pc

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** La porta (#8ahp): i programmi veri, mai copie nostre. Ognuno si apre col suo .desktop, così gli aggiornamenti restano loro. */
/** [file]: il progetto è la CARTELLA che contiene questo file (Godot: `project.godot`), non il file stesso.
 *  [nuovo]: ciò che il programma vuole in più per partire da un progetto vuoto («New project»). */
data class Programma(val stanza: String, val nome: String, val desktop: String, val estensioni: List<String>, val file: String? = null,
    val nuovo: List<String> = emptyList())

val PROGRAMMI = listOf(
    // senza `--empty` FilmCraft può aprirsi sul suo «Demo Project» con le clip finte (#n8h6)
    Programma("Video", "FilmCraft", "ai.storyteller.filmcraft.desktop", listOf("fcproj"), nuovo = listOf("--empty")),
    Programma("Photo", "PhotoCraft", "ai.storyteller.photocraft.desktop", listOf("pcraft", "psd", "psb", "pdn")),
    Programma("Design", "DesignCraft", "ai.storyteller.designcraft.desktop", listOf("designcraft", "idml", "indd", "indt")),
    Programma("Pixel", "Aseprite", "aseprite.desktop", listOf("aseprite", "ase")),
    Programma("3D", "Blender", "blender.desktop", listOf("blend")),
    Programma("Games", "Godot", "org.godotengine.Godot.desktop", emptyList(), file = PROGETTO_GODOT),
)

const val PROGETTO_GODOT = "project.godot"

fun programmaDi(f: String): Programma? = f.substringAfterLast('/').let { n -> PROGRAMMI.firstOrNull { it.file == n } }
    ?: f.substringAfterLast('.', "").lowercase().let { e -> PROGRAMMI.firstOrNull { e in it.estensioni } }

/** [cartella]: una cartella di clip dal telefono ([daMontare]); deciso quando la si legge, mai chiesto alla Box mentre si disegna (#fs18). */
/** [nome]: il nome che il progetto si dà (Godot: `config/name`), letto con l'indice; null = dal nome del file. */
/** [disegno]: la foto di un disegno su carta (#r2zh), percorso = la foto in <cartella>/Photos/ (Disegni.kt): stanza di PhotoCraft. */
/** [versione]: con quale Godot è fatto il gioco («4.7», da `config/features`), letta con l'indice; null = non si sa (#gz18). */
data class Voce(val percorso: String, val modificato: Long, val dimensione: Long, val cartella: Boolean = false, val nome: String? = null,
                val disegno: Boolean = false, val versione: String? = null)

/** Cosa è il progetto sul disco: il file, o la cartella per i programmi a cartella (Godot). Niente disco qui. */
fun progettoDi(v: Voce): File = File(v.percorso).let { f -> if (programmaDi(v.percorso)?.file != null) f.parentFile else f }

/** Il nome sulla scheda: quello che il progetto si dà, altrimenti il file senza estensione (o la cartella). */
fun nomeDi(v: Voce): String = v.nome ?: progettoDi(v).let { f -> if (v.cartella || f != File(v.percorso)) f.name else f.nameWithoutExtension }

val FILMCRAFT get() = PROGRAMMI.first { it.nome == "FilmCraft" }
val FOTOCRAFT get() = PROGRAMMI.first { it.nome == "PhotoCraft" }

/** La stanza di una voce: dal nome del file; una cartella di clip va nel Video. Niente disco qui: si chiama mentre si disegna. */
fun stanzaDi(v: Voce): Programma? = if (v.disegno) FOTOCRAFT else programmaDi(v.percorso) ?: if (v.cartella) FILMCRAFT else null

fun hash(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

/** I .desktop installati (utente, flatpak, sistema). */
fun trovaDesktop(nome: String): File? {
    val casa = System.getProperty("user.home")
    val dati = listOf(System.getenv("XDG_DATA_HOME") ?: "$casa/.local/share", "$casa/.local/share/flatpak/exports/share", "/var/lib/flatpak/exports/share") +
        (System.getenv("XDG_DATA_DIRS") ?: "/usr/local/share:/usr/share").split(':')
    return dati.map { File(it, "applications/$nome") }.firstOrNull { it.isFile }
}

fun campoDesktop(f: File, chiave: String): String? {
    var dentro = false
    for (r in f.readLines()) {
        val t = r.trim()
        if (t.startsWith("[")) dentro = t == "[Desktop Entry]"
        else if (dentro && t.startsWith("$chiave=")) return t.substringAfter('=')
    }
    return null
}

/** La riga Exec del .desktop → il comando, col file al posto di %f/%F/%u/%U (nessun file = il programma vuoto). Regole freedesktop: virgolette e codici %. */
fun comando(exec: String, file: String?): List<String> = comando(exec, listOfNotNull(file))

/** Come sopra, con più file (%F/%U li prendono tutti; %f/%u solo il primo). */
fun comando(exec: String, files: List<String>): List<String> {
    val parole = ArrayList<String>(); val b = StringBuilder(); var virg = false; var c = false; var i = 0
    while (i < exec.length) {
        val ch = exec[i]
        when {
            ch == '"' -> { virg = !virg; c = true }
            ch == '\\' && virg && i + 1 < exec.length -> { i++; b.append(exec[i]) }
            ch == ' ' && !virg -> { if (b.isNotEmpty() || c) parole += b.toString(); b.clear(); c = false }
            else -> b.append(ch)
        }
        i++
    }
    if (b.isNotEmpty() || c) parole += b.toString()
    val out = ArrayList<String>()
    for (p in parole) when (p) {
        "%F", "%U" -> out += files
        "%f", "%u" -> files.firstOrNull()?.let { out += it }
        "%i", "%c", "%k" -> {}
        else -> out += p.replace("%%", "\u0000").replace(Regex("%[a-zA-Z]"), "").replace("\u0000", "%")
    }
    return out
}

fun comandoPer(p: Programma, file: String?): List<String>? = trovaDesktop(p.desktop)?.let { campoDesktop(it, "Exec") }?.let { comando(it, file) + if (file == null) p.nuovo else emptyList() }

/** «4.8.stable.official.6b1d9928d» → «4.8»; null se non comincia con una versione. */
fun versioneBreve(s: String): String? = Regex("""^(\d+\.\d+)(?![\d])""").find(s.trim())?.groupValues?.get(1)

/** La versione del Godot installato («4.8»), chiesta a lui: avvia un programma, quindi SOLO in sottofondo. Null = assente o illeggibile. */
fun godotInstallato(): String? = runCatching {
    val cmd = comandoPer(PROGRAMMI.first { it.file == PROGETTO_GODOT }, null) ?: return null
    val p = ProcessBuilder(cmd + "--version").senzaMemoriaEditor().redirectError(ProcessBuilder.Redirect.DISCARD).start()
    if (!p.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) { p.destroyForcibly(); return null }
    p.inputStream.bufferedReader().readText().lineSequence().firstNotNullOfOrNull(::versioneBreve)
}.getOrNull()

/** Godot riscrive project.godot di un gioco fatto con un'altra versione (#gz18): vero solo se le due si sanno e sono diverse. */
fun riscriverebbe(gioco: String?, installato: String?): Boolean = gioco != null && installato != null && gioco != installato

/** L'utente ha detto sì: per lo schermo la voce [v] è ormai di [installato], e non si chiede due volte. Solo in memoria: project.godot lo
 *  riscrive Godot, e il giro dopo rilegge la versione vera dal disco. */
fun confermata(voci: List<Voce>, v: Voce, installato: String?): List<Voce> =
    voci.map { if (it.percorso == v.percorso) it.copy(versione = installato) else it }

/** FilmCraft senza finestra, una casa sola (#fc18): un progetto nuovo con dentro le [clip]. Sovrascrive: chi chiama guarda prima. */
var filmcraftCli: (File, List<String>) -> List<String> = { progetto, clip ->
    listOf("flatpak", "run", "--command=filmcraft-cli", "ai.storyteller.filmcraft", "--save-as", progetto.path, "import") + clip }

/** Il progetto di una cartella di clip: [file] da aprire (null = non si è potuto fare) e cosa dire all'utente ([avviso]). */
data class Montaggio(val file: File?, val avviso: String? = null)

/** Una cartella di clip è un progetto vero col suo nome (#fc18: le clip sciolte finivano nel «Demo Project» mai salvato, che alla
 *  chiusura chiedeva di salvare e sembrava bloccato). Il .fcproj c'è già → quello, mai riscritto; altrimenti lo fa FilmCraft.
 *  Uno per volta: un secondo doppio clic aspetta e trova il primo. Lento (Box): SOLO in sottofondo.
 *  [nato]: solo quando il progetto nasce adesso (cartella, progetto). */
@Synchronized fun montaClip(d: File, nato: (File, File) -> Unit = { _, _ -> }): Montaggio {
    fun no(perche: String) = Montaggio(null, "FilmCraft could not make the project: $perche")
    // una lettura sola: se la Box cade fra due, un progetto che c'è sembrerebbe assente e verrebbe riscritto
    val figli = d.listFiles() ?: return no("the folder ${d.name} cannot be read right now")
    progettoDiClip(figli)?.let { return Montaggio(it) }
    val clip = clipDi(figli).ifEmpty { return no("there are no clips in ${d.name}") }
    val f = File(d, "${d.name}.fcproj")
    val uscita = File.createTempFile("filmcraft", ".txt", cartellaCache())
    try {
        val pr = ProcessBuilder(filmcraftCli(f, clip)).senzaMemoriaEditor().redirectErrorStream(true).redirectOutput(uscita).start()
        if (!pr.waitFor(5, java.util.concurrent.TimeUnit.MINUTES)) {
            pr.descendants().forEach { it.destroyForcibly() }; pr.destroyForcibly(); f.delete(); return no("it took more than 5 minutes")
        }
        val testo = uscita.readText().trim()
        if (pr.exitValue() != 0 || !f.isFile || f.length() == 0L) {
            f.delete()   // un progetto a metà si aprirebbe rotto per sempre
            return no(testo.lines().last().removePrefix("filmcraft-cli: ").ifBlank { "exit ${pr.exitValue()}" }.take(300))
        }
        // esce bene anche se di qualche clip non sa cosa farsene: «errors» nella sua risposta, e l'utente lo deve sapere
        val j = runCatching { JSONObject(testo.substring(testo.indexOf('{'))) }.getOrNull()
        val scartate = j?.optJSONArray("errors")?.let { a -> (0 until a.length()).map { a.getString(it).substringBefore(": ").substringAfterLast('/') } } ?: emptyList()
        if (scartate.size >= clip.size) { f.delete(); return no("it cannot read ${scartate.joinToString()}") }
        nato(d, f)
        return Montaggio(f, if (scartate.isEmpty()) null else "FilmCraft could not read ${scartate.joinToString()}: the project has the other clips")
    } catch (e: java.io.IOException) { return no(e.message ?: "it did not start") } finally { uscita.delete() }
}

/** Il programma [nome] (un percorso, o un nome nel PATH) c'è e si può eseguire? */
fun eseguibile(nome: String): Boolean =
    if ('/' in nome) File(nome).canExecute() else (System.getenv("PATH") ?: "").split(':').any { File(it, nome).canExecute() }

class ProgrammaAssente(nome: String) : java.io.IOException("$nome not found")

/** L'ambiente di un altro programma: senza la soglia di memoria che il lanciatore (bin/pc) mette per la RAM dell'Editor. Un posto
 *  solo: chi accende un programma vero (qui e in [Pesante]) passa da qui (#n8h6). */
fun ProcessBuilder.senzaMemoriaEditor(): ProcessBuilder = apply { environment().remove("MALLOC_MMAP_THRESHOLD_") }

/** Fa partire un programma staccato dall'Editor (chiudere l'Editor non lo chiude). `setsid -f` esce bene anche se il programma
 *  non c'è, e «Opening…» resterebbe lì per sempre: si guarda prima. */
var lancia: (List<String>) -> Unit = { cmd ->
    if (!eseguibile(cmd.first())) throw ProgrammaAssente(cmd.first())
    ProcessBuilder(listOf("setsid", "-f") + cmd).senzaMemoriaEditor().redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start() }

/** Apre [file] nel programma vero. Torna cosa dire se qualcosa non va, null = tutto bene. Una cartella di clip si apre come progetto ([montaClip]). */
fun apri(p: Programma, file: String?, nato: (File, File) -> Unit = { _, _ -> }): String? {
    val assente = "${p.nome} isn't installed on this PC"
    if (trovaDesktop(p.desktop) == null) return assente   // prima di montare le clip: FilmCraft senza finestra darebbe un errore oscuro
    // Box staccata: il programma si apriva lo stesso, su «File not found» (#n8h6)
    if (file != null && !File(file).exists()) return BOX_NON_APRE
    val m = file?.let(::File)?.takeIf { it.isDirectory }?.let { montaClip(it, nato) }
    if (m != null && m.file == null) return m.avviso   // niente ripiego sulle clip sciolte (#fc18)
    val cmd = comandoPer(p, m?.file?.path ?: file) ?: return assente
    return try { lancia(cmd); m?.avviso } catch (e: ProgrammaAssente) { assente } catch (e: Exception) { "${p.nome} did not start: ${e.message}" }
}

/** Il doppio clic su una scheda: l'avviso subito, il lavoro (Box, FilmCraft) fuori dal disegno (#fc18); [aperto] a cose fatte, anche lui fuori.
 *  Il ✓ messo sulla cartella di clip passa al progetto che ne nasce. */
fun apriVoce(p: Programma, v: Voce, segni: Segni, avvisa: (String?) -> Unit, aperto: () -> Unit): Thread {
    avvisa("Opening ${nomeDi(v)} in ${p.nome}…")
    return kotlin.concurrent.thread(isDaemon = true) { apri(p, sorgente(v)) { d, f -> runCatching { segni.passa(d.path, f.path) } }?.let(avvisa); aperto() }
}

fun apriCartella(d: File) { runCatching { lancia(listOf("xdg-open", d.absolutePath)) } }

/** L'icona del programma dal tema (png più grande, altrimenti svg). */
fun iconaDi(p: Programma): File? {
    val nome = trovaDesktop(p.desktop)?.let { campoDesktop(it, "Icon") } ?: return null
    if (nome.startsWith("/")) return File(nome).takeIf { it.isFile }
    val casa = System.getProperty("user.home")
    val basi = listOf("$casa/.local/share/icons", "$casa/.local/share/flatpak/exports/share/icons", "/var/lib/flatpak/exports/share/icons", "/usr/share/icons")
    for (s in listOf("512x512", "256x256", "128x128")) for (b in basi) File(b, "hicolor/$s/apps/$nome.png").takeIf { it.isFile }?.let { return it }
    for (b in basi) File(b, "hicolor/scalable/apps/$nome.svg").takeIf { it.isFile }?.let { return it }
    return listOf("png", "svg").map { File("/usr/share/pixmaps/$nome.$it") }.firstOrNull { it.isFile }
}

/** DesignCraft c'è per questo utente? Chiesto a flatpak una volta sola. Senza (un altro utente, una casa di prova) le sue anteprime
 *  non si possono fare ADESSO: non si segnano «impossibili» (15 schede erano rimaste con l'icona per sempre, #n8h6). */
private val designcraftTrovato by lazy { runCatching { ProcessBuilder("flatpak", "info", "ai.storyteller.designcraft").redirectErrorStream(true)
    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0 }.getOrDefault(false) }
var designcraftInstallato: () -> Boolean = { designcraftTrovato }

/** DesignCraft senza finestra (anteprime, PDF per la tasca), una casa sola (#7uzn): flatpak vede la cartella del file in sola lettura
 *  e quella dell'uscita; [soloPrima] = la prima pagina (per lui le pagine partono da 0), altrimenti tutte. */
fun designcraftCli(file: String, uscita: File, soloPrima: Boolean = false): List<String> =
    listOf("flatpak", "run", "--filesystem=${File(file).parent}:ro", "--filesystem=${uscita.parent}",
        "--command=designcraft-cli", "ai.storyteller.designcraft", "run", "--in", file) +
        (if (soloPrima) listOf("--page", "0") else emptyList()) + listOf("--export", uscita.path)
