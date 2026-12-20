package com.the151universe.art.pc

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/** Le anteprime: fatte coi programmi stessi (o ImageMagick), in cache, rifatte solo se il file cambia.
 *  Niente anteprima possibile = null (la scheda mostra l'icona del programma). */
object Anteprime {
    private val dir by lazy { File(cartellaCache(), "anteprime").apply { mkdirs() } }
    private val lavoro = Executors.newFixedThreadPool(2) { r -> Thread(r).apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val inCorso = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Ricetta dell'anteprima per estensione: cambia come si fa → si alza, e le vecchie si rifanno (blend: render 640×400). */
    val RICETTA = mapOf("blend" to "|r3")
    fun chiave(v: Voce) = hash("${v.percorso}|${v.modificato}|${v.dimensione}" + (RICETTA[v.percorso.substringAfterLast('.').lowercase()] ?: ""))
    private fun fatta(v: Voce) = File(dir, chiave(v) + ".png")
    private fun vuota(v: Voce) = File(dir, chiave(v) + ".none")

    /** Già pronta? Il file; altrimenti null e (se non tentata) la si prepara in sottofondo, poi [pronta]. */
    fun di(v: Voce, pronta: () -> Unit): File? {
        val f = fatta(v)
        if (f.isFile) return f
        if (!vuota(v).exists() && inCorso.add(f.name)) lavoro.execute {
            try { prepara(v, f); pronta() } catch (_: Exception) {} finally { inCorso.remove(f.name) }
        }
        return null
    }

    /** Per la tasca (giro senza finestra): pronta subito, fatta adesso se manca; null = nessuna anteprima possibile. */
    fun giaFatta(v: Voce): File? {
        val f = fatta(v)
        if (!f.isFile && !vuota(v).exists() && !File(v.percorso).isDirectory) runCatching { prepara(v, f) }
        return f.takeIf { it.isFile }
    }

    /** Uno script delle risorse (Blender): copiato in cache, riscritto se è cambiato. */
    fun risorsa(nome: String): File = File(cartellaCache(), nome).also { f ->
        val testo = Anteprime::class.java.getResource("/$nome")!!.readText()
        if (!f.isFile || f.readText() != testo) { val t = File(f.parentFile, ".${f.name}.${ProcessHandle.current().pid()}"); t.writeText(testo); t.renameTo(f) }
    }

    /** L'icona del programma in png (Blender è svg): una volta sola. */
    fun icona(p: Programma): File? {
        val sorg = iconaDi(p) ?: return null
        if (!sorg.name.endsWith(".svg")) return sorg
        val out = File(dir, "icona-" + hash(sorg.path) + ".png")
        if (!out.isFile) esegui(listOf("magick", "-background", "none", "-density", "300", sorg.path, "-resize", "256x256", out.path + ".part.png"), out)
        return out.takeIf { it.isFile }
    }

    private fun prepara(v: Voce, out: File) {
        val p = programmaDi(v.percorso) ?: return
        val part = File(out.path + ".part.png")
        val ok = when {
            p.nome == "Aseprite" -> esegui(listOf("aseprite", "-b", v.percorso, "--frame-range", "0,0", "--save-as", part.path), out)
            v.percorso.substringAfterLast('.').lowercase() in listOf("psd", "psb") ->
                esegui(listOf("magick", v.percorso + "[0]", "-thumbnail", "480x320", part.path), out)
            // DesignCraft disegna da sé la prima pagina (anche di un .indd); flatpak: la cartella del file in sola lettura
            p.nome == "DesignCraft" -> esegui(designcraftCli(v.percorso, part, pagina = 1), out)
            // Blender la disegna dalla camera della scena, 640×400 (la miniatura nel file è 128 px: sfocata sul telefono);
            // non ci riesce (nessun oggetto, file rotto) → la miniatura del file
            p.nome == "Blender" -> esegui(listOf("blender", "-b", v.percorso, "--python", risorsa("anteprima-3d.py").path, "--", part.path), out)
                || esegui(listOf("blender-thumbnailer", v.percorso, part.path), out)
            p.nome == "Godot" -> immagineGodot(File(v.percorso))?.let { esegui(listOf("magick", "-background", "none", "-density", "300", it.path, "-thumbnail", "480x320", part.path), out) } ?: false
            else -> dallaZip(v.percorso, part, out)
        }
        if (!ok) vuota(v).writeText("")
    }

    /** Un download (qui: un'anteprima) si guadagna il nome: .part, exit 0 E dimensione > 0, poi rinomina. */
    private fun esegui(cmd: List<String>, out: File): Boolean {
        val part = File(cmd.last())
        part.delete()
        val pr = runCatching { ProcessBuilder(listOf("nice", "-n", "19") + cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }.getOrNull() ?: return false
        if (!pr.waitFor(60, TimeUnit.SECONDS)) { pr.destroyForcibly(); part.delete(); return false }
        if (pr.exitValue() != 0 || !part.isFile || part.length() == 0L) { part.delete(); return false }
        return part.renameTo(out)
    }

    /** L'immagine di un gioco Godot: una schermata nella cartella del gioco (screenshot/preview/cover…), altrimenti
     *  l'icona che il progetto dichiara (`config/icon="res://…"`); null = nessuna (la scheda mostra l'icona di Godot). */
    fun immagineGodot(progetto: File): File? {
        val d = progetto.parentFile
        val foto = Regex("(?i)^(screenshot|screen|preview|cover|capture|thumb)[^/]*\\.(png|jpe?g|webp)$")
        (d.listFiles() ?: emptyArray()).filter { it.isFile && foto.matches(it.name) }.minByOrNull { it.name }?.let { return it }
        val icona = runCatching { progetto.useLines { r -> r.firstOrNull { it.startsWith("config/icon=") } } }.getOrNull()
            ?.substringAfter('=')?.trim()?.removeSurrounding("\"")?.removePrefix("res://") ?: return null
        return File(d, icona).takeIf { it.isFile && it.canonicalPath.startsWith(d.canonicalPath + "/") }
    }

    /** I formati in zip (progetti dei Craft, idml): la miniatura che il file porta dentro, se c'è. */
    private fun dallaZip(percorso: String, part: File, out: File): Boolean = runCatching {
        ZipFile(percorso).use { z ->
            val e = z.entries().asSequence().filter { !it.isDirectory && Regex("(?i)(thumb|preview|cover)[^/]*\\.(png|jpe?g)$").containsMatchIn(it.name) }
                .minByOrNull { it.name.length } ?: return@use false
            z.getInputStream(e).use { i -> part.outputStream().use { i.copyTo(it) } }
            part.length() > 0 && part.renameTo(out)
        }
    }.getOrDefault(false)
}
