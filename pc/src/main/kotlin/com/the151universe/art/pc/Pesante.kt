package com.the151universe.art.pc

import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/** I programmi pesanti delle anteprime e delle copie (magick, Blender, Aseprite, ffmpeg, DesignCraft, disegno.py) non portano mai giù il PC
 *  (#dr66 #oom20, 20/12: un .psd da 8,6 GB e i .psb da 3–7 GB: magick a 4,7 GB, earlyoom, il messaggio vocale della Machine rotto).
 *  - uno per volta fra Editor e tasca (lucchetto su file in cache + lucchetto del processo), nice 19 e disco a riposo;
 *  - RAM a tetto DURO dal kernel: `systemd-run --user --scope -p MemoryMax`; sfora → il kernel uccide solo lui;
 *  - file oltre [TETTO_FILE]: niente programma, la scheda resta semplice (l'icona del programma);
 *  - [esegui] col testimone: scritto prima di partire, tolto solo a riuscita → ucciso o morto a metà = non si riprova in giro. */
object Pesante {
    /** Oltre questo, niente anteprima né copia (20/12 sul PC di sviluppo: fino a 828 MB riesce sotto il tetto in ≤86 s; 2,9 GB no). */
    const val TETTO_FILE = 1L shl 30
    /** Tetto di RAM per programma: magick sotto 1 GiB (il resto va su disco), gli altri (render di Blender) 2 GiB. */
    const val TETTO_MAGICK = "1G"
    const val TETTO_ALTRI = "2G"
    /** disegno.py tiene la foto intera in RAM: 730 MB a 12 megapixel, 2,9 GB a 50 (misurato 24/12); oltre ~70 si ferma e lo dice. */
    const val TETTO_DISEGNO = "4G"

    fun troppoGrande(percorso: String): Boolean = File(percorso).let { it.isFile && it.length() > TETTO_FILE }

    /** systemd-run per utente c'è e risponde? Senza, restano il tetto dei file, uno per volta e i limiti di magick (detto su stderr, mai muto). */
    val tettoDuro: Boolean by lazy {
        val ok = runCatching {
            val p = ProcessBuilder("systemd-run", "--user", "--scope", "--quiet", "--collect", "-p", "MemoryMax=64M", "true")
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0
        }.getOrDefault(false)
        if (!ok) System.err.println("151 Editor: systemd-run --user non risponde: anteprime senza tetto duro di RAM (restano il tetto dei file e uno per volta)")
        ok
    }
    private val ionice: Boolean by lazy { eseguibile("ionice") }
    private fun tettoDi(cmd: List<String>) = if (cmd.first() == "magick") TETTO_MAGICK else TETTO_ALTRI

    /** Il comando vero: tetto duro (se c'è), nice 19, disco a riposo, magick coi suoi limiti. Tutti fanno exec: il PID è il programma. */
    fun comando(cmd: List<String>, tetto: String = tettoDi(cmd)): List<String> {
        val c = if (cmd.first() == "magick") listOf("magick") + MAGICK_LIMITI + cmd.drop(1) else cmd
        val scope = if (tettoDuro) listOf("systemd-run", "--user", "--scope", "--quiet", "--collect",
            "-p", "MemoryMax=$tetto", "-p", "MemorySwapMax=0") else emptyList()
        return scope + listOf("nice", "-n", "19") + (if (ionice) listOf("ionice", "-c", "3") else emptyList()) + c
    }

    /** "1G"/"2G"/"512M" in byte. */
    fun byte(t: String): Long = t.dropLast(1).toLong() * when (t.last()) { 'G' -> 1L shl 30; 'M' -> 1L shl 20; else -> 1L }

    /** RAM vera (VmRSS) del processo e di tutti i suoi figli: la seconda guardia, per chi scappa dal tetto duro
     *  (flatpak si fa un cgroup suo: DesignCraft usciva dallo scope, misurato 20/12) e per i PC senza systemd. */
    fun ram(p: ProcessHandle): Long = (listOf(p) + p.descendants().toList()).sumOf { h: ProcessHandle ->
        runCatching { File("/proc/${h.pid()}/status").useLines { r -> r.first { it.startsWith("VmRSS:") }.filter(Char::isDigit).toLong() * 1024 } }.getOrDefault(0L)
    }

    /** Aspetta la fine; oltre [tetto] di RAM (tutto l'albero) o oltre [ms]: uccide l'albero intero (figli prima) e torna false. */
    fun aspetta(pr: Process, tetto: String, ms: Long): Boolean {
        val fine = System.currentTimeMillis() + ms; val max = byte(tetto)
        while (!pr.waitFor(200, TimeUnit.MILLISECONDS)) {
            if (System.currentTimeMillis() > fine || ram(pr.toHandle()) > max) {
                pr.toHandle().descendants().forEach { it.destroyForcibly() }; pr.destroyForcibly(); pr.waitFor(10, TimeUnit.SECONDS)
                return false
            }
        }
        return true
    }

    private val qui = ReentrantLock()
    private val lucchetto by lazy { File(cartellaCache(), "pesante.lock") }

    /** Il turno: uno per volta fra i fili e fra i processi (Editor e timer). */
    private fun <T> turno(fai: () -> T): T {
        qui.lock()
        try { return RandomAccessFile(lucchetto, "rw").channel.use { ch -> ch.lock().use { fai() } } } finally { qui.unlock() }
    }

    /** Lancia [cmd] col turno in mano; null = è arrivato in fondo bene, altrimenti perché no. [errori]: dove va il suo stderr. */
    private fun lancia(cmd: List<String>, ms: Long, tetto: String, errori: File? = null): String? {
        File(MAGICK_TMP).apply { mkdirs() }.listFiles()?.forEach { it.delete() }   // gli avanzi di un magick ucciso (fino a 16 GiB): col turno in mano nessuno li usa
        val pr = try {
            ProcessBuilder(comando(cmd, tetto)).senzaMemoriaEditor().apply { environment()["MAGICK_TEMPORARY_PATH"] = MAGICK_TMP }
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(errori?.let(ProcessBuilder.Redirect::to) ?: ProcessBuilder.Redirect.DISCARD).start()
        } catch (e: java.io.IOException) { return "${cmd.first()} did not start: ${e.message}" }
        if (!aspetta(pr, tetto, ms)) return "stopped: more than $tetto of memory or ${ms / 60_000} minutes"
        return when (val e = pr.exitValue()) { 0 -> null; 137 -> "stopped: more than $tetto of memory"; else -> "${cmd.first()} failed (exit $e)" }   // 137 = ucciso dal kernel
    }

    /** Uno per volta: [cmd] scrive in [part]; riuscito (exit 0 E dimensione > 0) → rinominato in [out]. [testimone]: scritto dopo
     *  aver preso il turno, tolto solo a riuscita. */
    fun esegui(cmd: List<String>, part: File, out: File, attesa: Long, unita: TimeUnit, testimone: File? = null): Boolean = turno {
        part.delete()
        testimone?.let { t -> runCatching { t.parentFile?.mkdirs(); t.writeText(cmd.lastOrNull() ?: "") } }
        val ok = lancia(cmd, unita.toMillis(attesa), tettoDi(cmd)) == null && part.length() > 0 && part.renameTo(out)
        if (ok) testimone?.delete() else part.delete()
        ok
    }

    /** Uno per volta, per chi si scrive da sé le sue uscite (disegno.py): torna cosa è andato storto, con le parole del programma
     *  se ne ha dette; vuoto = tutto bene. */
    fun conErrori(cmd: List<String>, attesa: Long, unita: TimeUnit, tetto: String = tettoDi(cmd)): String = turno {
        val errori = File.createTempFile("errori", ".txt", cartellaCache())
        try {
            val perche = lancia(cmd, unita.toMillis(attesa), tetto, errori) ?: return@turno ""   // riuscito: eventuali avvertenze non sono errori
            val detto = errori.readText().trim()
            if (detto.isEmpty()) perche else if (perche.startsWith("stopped")) "$detto\n$perche" else detto
        } finally { errori.delete() }
    }
}

/** magick con la RAM a tetto anche da sé: oltre, la cache dei pixel va su disco (/var/tmp, non /tmp che è RAM). Misurato
 *  20/12 con 256 MiB/512 MiB sotto il tetto duro di 1 GiB: .psd da 50–828 MB riusciti (#oom20 #dr66). */
val MAGICK_LIMITI = listOf("-limit", "memory", "256MiB", "-limit", "map", "512MiB", "-limit", "disk", "16GiB", "-limit", "thread", "2")
const val MAGICK_TMP = "/var/tmp/151-editor-magick"
