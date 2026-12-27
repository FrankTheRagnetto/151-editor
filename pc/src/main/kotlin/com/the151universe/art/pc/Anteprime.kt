package com.the151universe.art.pc

import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/** La coda delle anteprime: l'ultima chiesta per prima, come sul telefono (#ap18). Dopo uno scorrimento lungo le schede sullo
 *  schermo non aspettano tutte quelle passate; [davanti] = richiesta di nuovo mentre era in coda, cioè è tornata sullo schermo. */
class UltimaPrima : java.util.concurrent.LinkedBlockingDeque<Runnable>() {
    override fun offer(e: Runnable) = offerFirst(e)
    fun davanti(e: Runnable) { if (remove(e)) offerFirst(e) }
}

/** Le anteprime: fatte coi programmi stessi (o ImageMagick), in cache, rifatte solo se il file cambia.
 *  Niente anteprima possibile = null (la scheda mostra l'icona del programma). */
object Anteprime {
    private val dir by lazy { File(cartellaCache(), "anteprime").apply { mkdirs() } }
    // una alla volta (#dr66): due magick insieme su .psd giganti erano 9 GB
    private val coda = UltimaPrima()
    private val lavoro = java.util.concurrent.ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, coda) { r -> Thread(r).apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val inCorso = java.util.concurrent.ConcurrentHashMap<String, Runnable>()

    /** Ricetta dell'anteprima per estensione: cambia come si fa → si alza, e le vecchie si rifanno, anche i .none (blend: render
     *  640×400, #vw18; r4: il fotogramma salvato vuoto si riprova a metà animazione, #n8h6; DesignCraft: chiedeva la seconda pagina,
     *  chi ne ha una sola restava senza, #n8h6). */
    val RICETTA = mapOf("blend" to "|r4") + PROGRAMMI.first { it.nome == "DesignCraft" }.estensioni.associateWith { "|r2" }
    fun chiave(v: Voce) = hash("${v.percorso}|${v.modificato}|${v.dimensione}" + (RICETTA[v.percorso.substringAfterLast('.').lowercase()] ?: ""))
    private fun fatta(v: Voce) = File(dir, chiave(v) + ".png")
    private fun vuota(v: Voce) = File(dir, chiave(v) + ".none")

    /** Già pronta? Il file; altrimenti null e (se non tentata) la si prepara in sottofondo, poi [pronta] (non
     *  se il file adesso non si legge: lo schermo si ridisegnerebbe e la richiederebbe senza fine). */
    fun di(v: Voce, pronta: () -> Unit): File? {
        buona(v)?.let { return it }
        val f = fatta(v)
        if (vuota(v).exists()) return null
        val r = Runnable { try { prepara(v, f); if (!manca(v)) pronta() } catch (_: Exception) {} finally { inCorso.remove(f.name) } }
        val gia = inCorso.putIfAbsent(f.name, r)
        if (gia == null) lavoro.execute(r) else coda.davanti(gia)
        return null
    }

    /** Per la tasca (giro senza finestra): pronta subito, fatta adesso se manca; null = nessuna anteprima possibile. */
    fun giaFatta(v: Voce, prepara: Boolean = true): File? {
        val f = fatta(v)
        if (prepara && buona(v) == null && manca(v)) runCatching { prepara(v, f) }
        if (prepara) runCatching { stringi(f) }   // quelle fatte prima che DesignCraft avesse un tetto: una volta, nel giro del timer
        return f.takeIf { it.isFile }
    }

    /** Un'anteprima oltre [LATO] px per lato si rimpicciolisce sul posto. DesignCraft disegna la pagina alla sua misura vera: uno
     *  striscione usciva 4082×11962 px, 186 MB da aprire, e la pagina si fermava due volte a ogni ingresso nella stanza (#n8h6).
     *  La misura si legge dalla testa del file (24 byte), senza aprirlo. Vero = rimpicciolita. */
    fun stringi(f: File): Boolean {
        val t = ByteArray(24); if (!f.isFile || f.inputStream().use { it.read(t) } < 24) return false
        fun n(i: Int) = java.nio.ByteBuffer.wrap(t, i, 4).int
        if (t[1] != 'P'.code.toByte() || t[2] != 'N'.code.toByte() || (n(16) <= LATO && n(20) <= LATO)) return false
        return esegui(listOf("magick", f.path, "-thumbnail", "${LATO}x$LATO>", File(f.path + ".part.png").path), f)
    }
    const val LATO = 1280

    /** L'anteprima pronta, se ha qualcosa da vedere. Quelle fatte prima di [CONTROLLATE] si guardano una volta sola (la data lo
     *  ricorda): rifarle tutte per una trentina di trasparenti sarebbero ore. */
    private fun buona(v: Voce): File? {
        val f = fatta(v)
        if (!f.isFile || f.lastModified() >= CONTROLLATE) return f.takeIf { it.isFile }
        if (siVede(f)) { f.setLastModified(maxOf(System.currentTimeMillis(), CONTROLLATE)); return f }
        f.delete(); vuota(v).writeText(""); return null
    }
    private const val CONTROLLATE = 1_798_329_600_000L   // 27/12/2026 (era 26/12: riguardate una volta col lettore giusto)

    /** C'è almeno un punto non trasparente? Un'immagine tutta trasparente era una scheda vuota: meglio l'icona del programma.
     *  La guarda lo stesso lettore che la disegna (Skia): quello di Java legge pieno un PNG grigio a 1 bit tutto trasparente
     *  (bianco con la trasparenza nel tRNS, come esce da un .psd vuoto) e 7 schede restavano vuote senza icona (#n8h6). */
    fun siVede(png: File): Boolean {
        val i = runCatching { org.jetbrains.skia.Image.makeFromEncoded(png.readBytes()) }.getOrNull() ?: return true
        try {
            if (i.isOpaque) return true
            val b = org.jetbrains.skia.Bitmap()
            try {
                if (!b.allocPixels(org.jetbrains.skia.ImageInfo.makeA8(i.width, i.height)) || !i.readPixels(b)) return true
                return b.readPixels()?.any { it != 0.toByte() } ?: true
            } finally { b.close() }
        } finally { i.close() }
    }

    /** Ancora da fare (né pronta né tentata): il giro del timer la conta fra quelle rimandate. */
    fun manca(v: Voce): Boolean = !fatta(v).isFile && !vuota(v).exists() && (v.cartella || !File(v.percorso).isDirectory)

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

    /** Fa l'anteprima; se non riesce lo segna per sempre (.none, #dr66), ma solo se il file si legge: con la Box caduta non è il
     *  file a non potersi fare, e si riprova; lo stesso se il programma che la disegna qui non c'è ([designcraftInstallato]). */
    private fun prepara(v: Voce, out: File) {
        if (!siLegge(v)) return
        if (!v.disegno && !v.cartella && programmaDi(v.percorso)?.nome == "DesignCraft" && !designcraftInstallato()) return
        if (disegna(v, out)) { if (siVede(out)) return else out.delete() }
        if (siLegge(v)) vuota(v).writeText("") else vuota(v).delete()
    }

    /** L'anteprima col programma della voce; falso = non riuscita. */
    private fun disegna(v: Voce, out: File): Boolean {
        val part = File(out.path + ".part.png")
        fun prova(vararg cmd: String) = esegui(cmd.asList(), out, vuota(v))
        // un disegno (#dnh8): la copia pulita (o la foto, finché non c'è), girata come l'ha scattata il telefono
        if (v.disegno) return prova("magick", sorgente(v) + "[0]", "-auto-orient", "-thumbnail", "640x400", part.path)
        // una cartella di clip dal telefono (#up20): un fotogramma della prima clip, a 1 s (o al primo se è più corta)
        fun fotogramma(d: File): Boolean {
            val clip = clipDi(d).firstOrNull() ?: return false
            return prova("ffmpeg", "-v", "error", "-y", "-ss", "1", "-i", clip, "-frames:v", "1", "-vf", "scale=640:-2", part.path)
                || prova("ffmpeg", "-v", "error", "-y", "-i", clip, "-frames:v", "1", "-vf", "scale=640:-2", part.path)
        }
        if (v.cartella) return fotogramma(File(v.percorso))
        if (Pesante.troppoGrande(v.percorso)) return false   // oltre il tetto (#dr66): nessun programma, la scheda resta semplice (l'icona)
        return when (programmaDi(v.percorso)?.nome) {
            "Aseprite" -> prova("aseprite", "-b", v.percorso, "--frame-range", "0,0", "--save-as", part.path)
            // DesignCraft disegna da sé la prima pagina (anche di un .indd); flatpak: la cartella del file in sola lettura
            "DesignCraft" -> prova(*designcraftCli(v.percorso, part, soloPrima = true).toTypedArray()).also { if (it) stringi(out) }
            // Blender la disegna dalla camera della scena, 640×400 (la miniatura nel file è 128 px: sfocata sul telefono, #vw18);
            // non ci riesce (nessun oggetto, file rotto) → la miniatura del file
            "Blender" -> prova("blender", "-b", "--python", risorsa("anteprima-3d.py").also { risorsa("apri-3d.py") }.path, "--", v.percorso, part.path)
                || prova("blender-thumbnailer", v.percorso, part.path)
            "Godot" -> immagineGodot(File(v.percorso))?.let { prova("magick", "-background", "none", "-density", "300", it.path, "-thumbnail", "480x320", part.path) } ?: false
            else -> if (File(v.percorso).extension.lowercase() in listOf("psd", "psb")) prova("magick", v.percorso + "[0]", "-thumbnail", "480x320", part.path)
                // il progetto fatto da una cartella di clip (#fc18) non porta miniatura: resta il fotogramma che la scheda aveva
                else dallaZip(v.percorso, part, out) || File(v.percorso).parentFile.let { File(it, NUOVO).isFile && fotogramma(it) }
        }
    }

    /** Un download (qui: un'anteprima) si guadagna il nome: .part, exit 0 E dimensione > 0, poi rinomina. Uno per volta, RAM a
     *  tetto duro ([Pesante]); [testimone] (il .none) resta se il programma è ucciso o l'Editor muore a metà: non si riprova (#dr66). */
    private fun esegui(cmd: List<String>, out: File, testimone: File? = null): Boolean =
        Pesante.esegui(cmd, File(cmd.last()), out, 60, TimeUnit.SECONDS, testimone)

    /** L'immagine di un gioco Godot (#gd18): una schermata nella cartella del gioco (screenshot/preview/cover…), altrimenti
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
