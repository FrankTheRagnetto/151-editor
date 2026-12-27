package com.the151universe.art

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpProgressMonitor
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Il materiale del telefono verso la tasca (#ph18, #up20): `tasca/caricati/<nome>-<unico>/<file>`, i segni (col nome vero in
 * [NOME]), poi `.pronto`. Una cartella per caricamento: due con lo stesso nome non si toccano (#n8h6). Il PC lo porta in
 * Material/Uploads/<nome>/ (video in FilmCraft, foto di disegni col segno [DISEGNI] in PhotoCraft). A flusso (un video da 1 GB non entra in memoria:
 * BoxFile.putAtomic vuole i byte interi, ed è gemello di quello di 151 Health, quindi qui una connessione a parte con
 * le STESSE regole di BoxFile: chiave, known_hosts stretti, solo publickey, porta 23 e poi la riserva 22).
 * Ogni clip prima come `.part`, rinominata solo intera: il PC non vede mai un video a metà.
 * Una foto di disegno va com'è, byte per byte; solo i formati che il PC non apre (HEIC…) si girano in JPEG ([FotoTelefono]).
 */
object TascaCarica {
    /** Lo stesso nome di `DISEGNI` in Tasca.kt del PC (il muro di test.sh li confronta). */
    const val DISEGNI = ".151-editor-disegni"
    /** Il caricamento è materiale (#up20): il PC lo mette in Material/Uploads/<nome>; dentro, il programma. Uguale in Tasca.kt. */
    const val MATERIALE = ".151-editor-materiale"
    /** Dentro, il nome vero del caricamento: quello della cartella porta in più un pezzo unico (#n8h6). Uguale in Tasca.kt. */
    const val NOME = ".151-editor-nome"

    /** La cartella di un caricamento in tasca/caricati/: mai la stessa per due caricamenti, anche con lo stesso nome. */
    fun cartellaUnica(progetto: String): String = TascaDati.nomeFile(progetto) + "-" + java.util.UUID.randomUUID().toString().take(8)

    /** «Isola.jpg» per una foto sola, «Isola 1.jpg», «Isola 2.jpg»… per tante; l'estensione resta quella della foto. */
    fun nomeDisegno(progetto: String, originale: String?, i: Int, quante: Int): String {
        val est = originale?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() && it.length <= 5 } ?: "jpg"
        return (if (quante == 1) progetto else "$progetto ${i + 1}") + ".$est"
    }

    /** La porta che ha risposto l'ultima volta: si prova per prima, come in BoxFile. */
    @Volatile private var buona = 0

    /** La regola di BoxFile.sftp: prima la porta che va ([buona] o la sua), se non risponde l'altra. Rende la connessione e la porta. */
    fun <T> conRiserva(porta: Int, riserva: Int, buona: Int, collega: (Int) -> T): Pair<T, Int> {
        val prima = if (buona != 0) buona else porta
        return try { collega(prima) to prima } catch (e: JSchException) {
            val altra = if (prima == porta) riserva else porta
            if (altra == 0 || altra == prima) throw e
            collega(altra) to altra
        }
    }

    private fun collega(c: ReteBox.Consegna, p: Int): Session {
        val j = JSch()
        j.addIdentity("151-box", c.chiave.toByteArray(), null, null)
        j.setKnownHosts(ByteArrayInputStream(c.noti.toByteArray()))
        val s = j.getSession(c.utente, c.host, p)
        s.setConfig("StrictHostKeyChecking", "yes")
        s.setConfig("PreferredAuthentications", "publickey")
        s.setConfig("server_host_key", "ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256")
        s.setConfig("kex", "diffie-hellman-group-exchange-sha256,diffie-hellman-group16-sha512,diffie-hellman-group18-sha512")
        s.setConfig("PubkeyAcceptedAlgorithms", "ecdsa-sha2-nistp256")
        s.setServerAliveInterval(20_000)
        s.connect(15_000)
        return s
    }

    /** [girate]: quante foto sono partite in JPEG invece che byte per byte (la frase di fine non deve dire «exact copy»).
     *  [cartella]: dove sono in tasca/caricati/, la chiave con cui il PC dirà che è arrivato. */
    class Esito(val caricate: Int, val errore: String?, val girate: Int = 0, val cartella: String = "")

    /** Bloccante, mai sul thread principale. [avanza] (byte fatti, byte totali), dal filo del lavoro. */
    fun carica(ctx: Context, progetto: String, clip: List<Uri>, disegni: Boolean = false, programma: String? = null, avanza: (Long, Long) -> Unit): Esito {
        val c = BoxEditor.consegna ?: return Esito(0, "This phone is not connected to the Box.")
        if (!ReteBox.puo(c.host, c.porta)) return Esito(0, "This phone is not connected to the Box.")
        val unica = cartellaUnica(progetto)
        val cartella = (if (c.base.isEmpty()) "" else c.base + "/") + "tasca/caricati/" + unica
        val cr = ctx.contentResolver
        val pesi = clip.map { u -> cr.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L }
        val totale = pesi.sum().coerceAtLeast(1L)
        var fatto = 0L; var n = 0; var girate = 0
        var s: Session? = null
        return try {
            s = conRiserva(c.porta, ReteBox.riserva(c), buona) { p -> collega(c, p) }.also { buona = it.second }.first
            val f = s.openChannel("sftp") as ChannelSftp
            f.connect(15_000)
            var d = ""
            for (parte in cartella.split('/')) { d = if (d.isEmpty()) parte else "$d/$parte"; try { f.mkdir(d) } catch (_: Exception) {} }
            val usati = HashSet<String>()
            for ((i, u) in clip.withIndex()) {
                val nome0 = cr.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                val girata = if (disegni && TascaDati.daConvertire(cr.getType(u), nome0)) FotoTelefono.inJpeg(ctx, u) else null
                // il selettore di foto dà il numero interno («15180.jpg»): un disegno prende il nome del progetto (#r2zh)
                var nome = TascaDati.nomeFile(if (disegni) nomeDisegno(progetto, if (girata != null) "foto.jpg" else nome0, i, clip.size) else nome0 ?: "clip ${i + 1}.mp4")
                while (!usati.add(nome)) nome = "${i + 1}-$nome"
                val part = "$cartella/.$nome.part"
                val base = fatto; if (girata != null) girate++
                try { (girata?.inputStream() ?: cr.openInputStream(u))?.use { ins ->
                    f.put(ins, part, object : SftpProgressMonitor {
                        var qui = 0L
                        override fun init(op: Int, src: String?, dest: String?, max: Long) {}
                        override fun count(count: Long): Boolean { qui += count; avanza(base + qui, totale); return true }
                        override fun end() {}
                    }, ChannelSftp.OVERWRITE)
                } ?: throw IOException("can't read ${nome0 ?: if (disegni) "a photo" else "a video"}")
                } finally { girata?.delete() }
                f.rename(part, "$cartella/$nome")
                fatto = base + pesi[i]; n++
            }
            programma?.let { f.put(ByteArrayInputStream(it.toByteArray()), "$cartella/$MATERIALE") }   // prima del .pronto, come il segno dei disegni
            if (disegni) f.put(ByteArrayInputStream(ByteArray(0)), "$cartella/$DISEGNI")   // prima del .pronto: il PC sa già dove vanno
            f.put(ByteArrayInputStream(TascaDati.nomeFile(progetto).toByteArray()), "$cartella/$NOME")
            f.put(ByteArrayInputStream(ByteArray(0)), "$cartella/.pronto")
            f.disconnect()
            Esito(n, null, girate, unica)
        } catch (e: Exception) {
            Esito(n, "Upload stopped: ${e.message ?: e.javaClass.simpleName}")
        } finally { s?.disconnect() }
    }
}
