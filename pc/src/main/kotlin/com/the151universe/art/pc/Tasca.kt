package com.the151universe.art.pc

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * La tasca del telefono: il telefono non tocca mai Projects. Il PC gli prepara, nella cartella che la sua chiave
 * della Box vede (`tasca/`), l'elenco dei progetti e una copia leggibile di ognuno; e porta in Projects quello che il
 * telefono chiede (rinomina, cestino, completato) e i video che carica.
 *
 *   tasca/indice.json                {aggiornato, voci:[{id, rel, programma, nome, cartella, completato, copia, anteprima}]}
 *   tasca/copie/<id>.glb|gif|png|pdf  Blender in 3D con le animazioni, Aseprite animato, foto, InDesign in PDF
 *   tasca/anteprime/<id>.png
 *   tasca/azioni/<qualcosa>.json     {tipo: rinomina|cestina|completato, rel, nuovo?, si?}  (le scrive il telefono)
 *   tasca/caricati/<nome>/…          video del telefono; `.pronto` quando sono arrivati tutti → Projects/Video/<nome>/
 *
 * id = impronta di percorso+data+peso: un file cambiato ha un id nuovo, quindi una copia nuova (InDesign salvato = PDF nuovo).
 */
const val NUOVO = ".151-editor-nuovo"   // una cartella di video arrivata dal telefono: è un «To do» di FilmCraft finché non ha un .fcproj
private val VIDEO = setOf("mp4", "mov", "m4v", "mkv", "webm", "avi", "3gp")

fun Voce.id() = hash("$percorso|$modificato|$dimensione")

class Tasca(private val radice: File, private val dir: File) {
    private val copie = File(dir, "copie"); private val anteprime = File(dir, "anteprime")
    private val azioni = File(dir, "azioni"); private val caricati = File(dir, "caricati")
    val segni = Segni(radice)

    /** Le richieste del telefono, nell'ordine in cui sono arrivate; ognuna tolta solo dopo essere stata fatta (o rifiutata). */
    fun eseguiAzioni(): List<String> {
        val esiti = ArrayList<String>()
        for (f in (azioni.listFiles() ?: emptyArray()).filter { it.name.endsWith(".json") }.sortedBy { it.name }) {
            val j = runCatching { JSONObject(f.readText()) }.getOrNull()
            val esito = if (j == null) "illeggibile" else esegui(j)
            esiti += "${f.name}: $esito"
            f.delete()
        }
        return esiti
    }

    private fun esegui(j: JSONObject): String {
        val rel = j.optString("rel")
        val f = File(radice, rel)
        // mai fuori da Projects: niente «..», niente percorsi assoluti
        if (rel.isBlank() || rel.startsWith("/") || rel.split('/').any { it == ".." } || !f.exists()) return "rifiutata: $rel"
        // i giochi Godot dal telefono si guardano soltanto: rinominare project.godot romperebbe il gioco
        if (programmaDi(rel)?.file != null) return "rifiutata: solo da guardare"
        return when (j.optString("tipo")) {
            "completato" -> { segni.segnaCompletato(f.path, j.optBoolean("si", true)); "fatto" }
            "cestina" -> cestina(f, radice) ?: "fatto"
            "rinomina" -> {
                val nuovo = j.optString("nuovo").trim()
                if (nuovo.isEmpty() || nuovo.contains('/') || nuovo.startsWith(".")) return "rifiutata: nome «$nuovo»"
                val est = if (f.isFile && f.name.contains('.')) "." + f.name.substringAfterLast('.') else ""
                val dest = File(f.parentFile, if (est.isNotEmpty() && !nuovo.endsWith(est, true)) nuovo + est else nuovo)
                if (dest.exists()) return "rifiutata: «${dest.name}» c'è già"
                val eraFatto = segni.completato(f.path)
                Files.move(f.toPath(), dest.toPath())
                if (eraFatto) { segni.segnaCompletato(f.path, false); segni.segnaCompletato(dest.path, true) }
                "fatto"
            }
            else -> "rifiutata: tipo"
        }
    }

    /** I video arrivati per intero (`.pronto`) vanno in Projects/Video/<nome>/ con il segno «nuovo». */
    fun portaCaricati(): List<String> {
        val fatti = ArrayList<String>()
        for (d in caricati.listFiles() ?: emptyArray()) {
            if (!d.isDirectory || !File(d, ".pronto").isFile) continue
            val nome = d.name.trim().ifEmpty { "New project" }
            var dest = File(radice, "Video/$nome"); var n = 2
            while (dest.exists()) dest = File(radice, "Video/$nome ${n++}")
            dest.parentFile.mkdirs()
            File(d, ".pronto").delete()
            Files.move(d.toPath(), dest.toPath())
            File(dest, NUOVO).writeText("")
            fatti += dest.relativeTo(radice).path
        }
        return fatti
    }

    /** Copie, anteprime e indice per le voci visibili; le copie che non servono più si tolgono. */
    fun aggiorna(voci: List<Voce>, convertitore: (Voce, File) -> Boolean = ::converti) {
        copie.mkdirs(); anteprime.mkdirs()
        val out = JSONArray(); val tenute = HashSet<String>()
        for (v in voci) {
            val p = programmaDi(v.percorso) ?: if (File(v.percorso).isDirectory) PROGRAMMI.first { it.nome == "FilmCraft" } else continue
            val id = v.id(); val f = progettoDi(v)   // Godot: la cartella del gioco
            val ext = estensioneCopia(v)
            var copia: String? = null
            if (ext != null) {
                val c = File(copie, "$id${RICETTA[ext] ?: ""}.$ext")
                if (c.isFile || convertitore(v, c)) { copia = c.name; tenute += c.name }
            }
            // il nome porta la chiave dell'anteprima: file cambiato o ricetta nuova = nome nuovo, e il telefono la riscarica
            // (prima restava «$id.png» per sempre e il telefono teneva la vecchia)
            var anteprima: String? = null
            Anteprime.giaFatta(v)?.let { a ->
                val dst = File(anteprime, "$id-${a.nameWithoutExtension.take(10)}.png")
                if (!dst.isFile) runCatching { val t = File(anteprime, ".${dst.name}.part"); a.copyTo(t, overwrite = true); t.renameTo(dst) }
                if (dst.isFile) { tenute += dst.name; anteprima = dst.name }
            }
            out.put(JSONObject().put("id", id).put("rel", File(v.percorso).relativeTo(radice).path).put("programma", p.nome).put("stanza", p.stanza)
                .put("nome", nomeDi(v)).put("cartella", dove(f, radice))
                .put("completato", segni.completato(f.path)).put("quando", v.modificato)
                .put("copia", copia ?: JSONObject.NULL).put("anteprima", anteprima ?: JSONObject.NULL))
        }
        scriviAtomico(File(dir, "indice.json"), JSONObject().put("aggiornato", System.currentTimeMillis()).put("voci", out).toString())
        for (d in listOf(copie, anteprime)) for (x in d.listFiles() ?: emptyArray()) if (x.name !in tenute) x.delete()
    }

    companion object {
        /** Ricetta della copia: cambia quando cambia come si fa la copia, così le vecchie si rifanno (glb: colori come in Blender). */
        val RICETTA = mapOf("glb" to "-c4")

        fun estensioneCopia(v: Voce): String? {
            if (File(v.percorso).isDirectory) return null
            return when (programmaDi(v.percorso)?.nome) {
                "Blender" -> "glb"; "Aseprite" -> "gif"; "PhotoCraft" -> "png"; "DesignCraft" -> "pdf"; else -> null
            }
        }

        /** La copia leggibile dal telefono, fatta coi programmi veri; .part finché non è intera (un troncato non prende il nome). */
        fun converti(v: Voce, out: File): Boolean {
            val part = File(out.parentFile, ".${out.name}.part.${out.extension}")
            part.delete()
            val cmd = when (out.extension) {
                "glb" -> listOf("blender", "-b", v.percorso, "--python", scriptColori().path, "--", part.path)
                "gif" -> listOf("aseprite", "-b", v.percorso, "--save-as", part.path)
                "png" -> listOf("magick", v.percorso + "[0]", "-resize", "2048x2048>", part.path)
                "pdf" -> designcraftCli(v.percorso, part)
                else -> return false
            }
            val pr = runCatching { ProcessBuilder(listOf("nice", "-n", "19") + cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }.getOrNull() ?: return false
            if (!pr.waitFor(10, TimeUnit.MINUTES)) { pr.destroyForcibly(); part.delete(); return false }
            if (pr.exitValue() != 0 || !part.isFile || part.length() == 0L) { part.delete(); return false }
            return part.renameTo(out)
        }

        /** colori-3d.py (risorsa): ogni superficie col colore che ha in Blender, poi l'export glTF. */
        fun scriptColori(): File = Anteprime.risorsa("colori-3d.py")
    }
}

/** Dove sta un progetto, per la scheda del telefono: la cartella dentro Projects, o «PC: ~/…» per un gioco che vive sul PC. */
fun dove(f: File, radice: File): String = if (f.path.startsWith(radice.absolutePath + "/")) f.parentFile.relativeTo(radice).path
    else "PC: " + f.parent.replaceFirst(System.getProperty("user.home"), "~")

/** Le cartelle di video arrivate dal telefono (segno [NUOVO], ancora senza .fcproj): voci di FilmCraft da aprire con le clip dentro. */
fun daMontare(radice: File): List<Voce> =
    (File(radice, "Video").listFiles() ?: emptyArray()).filter { d ->
        d.isDirectory && File(d, NUOVO).isFile && d.listFiles()?.none { it.name.endsWith(".fcproj", true) } == true
    }.map { Voce(it.absolutePath, it.lastModified(), 0, cartella = true) }

fun clipDi(d: File): List<String> = (d.listFiles() ?: emptyArray()).filter { it.isFile && it.extension.lowercase() in VIDEO }.sortedBy { it.name }.map { it.absolutePath }

/** Un giro senza finestra (timer): rilegge Projects, fa ciò che il telefono ha chiesto, porta i video, aggiorna la tasca. */
fun giroTasca(argomenti: Array<String> = emptyArray()): Int {
    val r = Impostazioni.cartella() ?: run { System.err.println("nessuna cartella dei progetti scelta"); return 2 }
    val dir = Impostazioni.tasca() ?: run { System.err.println("nessuna tasca nelle impostazioni"); return 2 }
    val lock = File(cartellaCache(), "tasca.lock")
    java.io.RandomAccessFile(lock, "rw").channel.use { ch ->
        val l = ch.tryLock() ?: run { println("un altro giro è in corso"); return 0 }
        try {
            val t = Tasca(r, dir)
            val fatte = t.eseguiAzioni().onEach(::println)
            val arrivati = t.portaCaricati().onEach { println("arrivato: $it") }
            // ogni 5 minuti costa poco: si rilegge Projects (un minuto di Box) solo se qualcosa è cambiato o ogni mezz'ora
            val i = Indice(r)
            val fresco = System.currentTimeMillis() - File(dir, "indice.json").lastModified() < 30 * 60_000L
            if (fatte.isEmpty() && arrivati.isEmpty() && fresco && "--subito" !in argomenti) { println("tasca: niente di nuovo"); return 0 }
            val voci = i.rileggi(t.segni.nascoste, altre = Impostazioni.altre()) ?: return 1
            t.aggiorna(voci.filter { !t.segni.nascosto(it.percorso) } + daMontare(r))
            println("tasca: ${voci.size} progetti")
        } finally { l.release() }
    }
    return 0
}
