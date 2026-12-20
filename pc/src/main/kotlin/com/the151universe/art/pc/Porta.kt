package com.the151universe.art.pc

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** La porta: i programmi veri, mai copie nostre. Ognuno si apre col suo .desktop, così gli aggiornamenti restano loro. */
/** [file]: il progetto è la CARTELLA che contiene questo file (Godot: `project.godot`), non il file stesso. */
data class Programma(val stanza: String, val nome: String, val desktop: String, val estensioni: List<String>, val file: String? = null)

val PROGRAMMI = listOf(
    Programma("Video", "FilmCraft", "ai.storyteller.filmcraft.desktop", listOf("fcproj")),
    Programma("Photo", "PhotoCraft", "ai.storyteller.photocraft.desktop", listOf("pcraft", "psd", "psb", "pdn")),
    Programma("Design", "DesignCraft", "ai.storyteller.designcraft.desktop", listOf("designcraft", "idml", "indd", "indt")),
    Programma("Pixel", "Aseprite", "aseprite.desktop", listOf("aseprite", "ase")),
    Programma("3D", "Blender", "blender.desktop", listOf("blend")),
    Programma("Games", "Godot", "org.godotengine.Godot.desktop", emptyList(), file = PROGETTO_GODOT),
)

const val PROGETTO_GODOT = "project.godot"

fun programmaDi(f: String): Programma? = f.substringAfterLast('/').let { n -> PROGRAMMI.firstOrNull { it.file == n } }
    ?: f.substringAfterLast('.', "").lowercase().let { e -> PROGRAMMI.firstOrNull { e in it.estensioni } }

/** [cartella]: una cartella di clip dal telefono (Tasca.daMontare); deciso quando la si legge, mai chiesto alla Box mentre si disegna. */
/** [nome]: il nome che il progetto si dà (Godot: `config/name`), letto con l'indice; null = dal nome del file. */
data class Voce(val percorso: String, val modificato: Long, val dimensione: Long, val cartella: Boolean = false, val nome: String? = null)

/** Cosa è il progetto sul disco: il file, o la cartella per i programmi a cartella (Godot). Niente disco qui. */
fun progettoDi(v: Voce): File = File(v.percorso).let { f -> if (programmaDi(v.percorso)?.file != null) f.parentFile else f }

/** Il nome sulla scheda: quello che il progetto si dà, altrimenti il file senza estensione (o la cartella). */
fun nomeDi(v: Voce): String = v.nome ?: progettoDi(v).let { f -> if (v.cartella || f != File(v.percorso)) f.name else f.nameWithoutExtension }

/** La stanza di una voce: dal nome del file; una cartella di clip va nel Video. Niente disco qui: si chiama mentre si disegna. */
fun stanzaDi(v: Voce): Programma? = programmaDi(v.percorso) ?: if (v.cartella) PROGRAMMI[0] else null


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

fun comandoPer(p: Programma, file: String?): List<String>? = trovaDesktop(p.desktop)?.let { campoDesktop(it, "Exec") }?.let { comando(it, file) }
fun comandoPer(p: Programma, files: List<String>): List<String>? = trovaDesktop(p.desktop)?.let { campoDesktop(it, "Exec") }?.let { comando(it, files) }

/** Apre [file] nel programma vero; staccato dall'Editor (chiudere l'Editor non chiude il programma). */
fun apri(p: Programma, file: String?): String? = apri(p, listOfNotNull(file))

/** Una cartella di clip arrivate dal telefono si apre col programma e tutte le clip dentro. */
fun apri(p: Programma, files: List<String>): String? {
    val tutti = files.flatMap { f -> if (File(f).isDirectory) clipDi(File(f)) else listOf(f) }
    val cmd = comandoPer(p, tutti) ?: return "${p.nome} is not installed"
    return runCatching {
        ProcessBuilder(listOf("setsid", "-f") + cmd).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start(); null
    }.getOrElse { "${p.nome} did not start: ${it.message}" }
}

fun apriCartella(d: File) { runCatching { ProcessBuilder("setsid", "-f", "xdg-open", d.absolutePath).start() } }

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

/** DesignCraft senza finestra (anteprime, PDF per la tasca), una casa sola: flatpak vede la cartella del file in sola lettura
 *  e quella dell'uscita; [pagina] = solo quella pagina, null = tutte. */
fun designcraftCli(file: String, uscita: File, pagina: Int? = null): List<String> =
    listOf("flatpak", "run", "--filesystem=${File(file).parent}:ro", "--filesystem=${uscita.parent}",
        "--command=designcraft-cli", "ai.storyteller.designcraft", "run", "--in", file) +
        (pagina?.let { listOf("--page", "$it") } ?: emptyList()) + listOf("--export", uscita.path)
