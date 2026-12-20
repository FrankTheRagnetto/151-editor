package com.the151universe.art

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.SftpProgressMonitor
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * I video del telefono verso la tasca: `tasca/caricati/<progetto>/<clip>`, poi `.pronto`; il PC li porta in
 * Projects/Video/<progetto>/ e li mette fra i «To do» di FilmCraft. A flusso (un video da 1 GB non entra in memoria:
 * BoxFile.putAtomic vuole i byte interi, quindi qui una connessione a parte con
 * le STESSE regole di BoxFile.collega: chiave, known_hosts stretti, solo publickey).
 * Ogni clip prima come `.part`, rinominata solo intera: il PC non vede mai un video a metà.
 */
object TascaCarica {
    class Esito(val caricate: Int, val errore: String?)

    /** Bloccante, mai sul thread principale. [avanza] (byte fatti, byte totali), dal filo del lavoro. */
    fun carica(ctx: Context, progetto: String, clip: List<Uri>, avanza: (Long, Long) -> Unit): Esito {
        val c = BoxEditor.consegna ?: return Esito(0, "This phone is not connected to the Box.")
        if (!ReteBox.puo(c.host, c.porta)) return Esito(0, "This phone is not connected to the Box.")
        val cartella = (if (c.base.isEmpty()) "" else c.base + "/") + "tasca/caricati/" + TascaDati.nomeFile(progetto)
        val cr = ctx.contentResolver
        val pesi = clip.map { u -> cr.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L }
        val totale = pesi.sum().coerceAtLeast(1L)
        var fatto = 0L; var n = 0
        val j = JSch()
        j.addIdentity("151-box", c.chiave.toByteArray(), null, null)
        j.setKnownHosts(ByteArrayInputStream(c.noti.toByteArray()))
        val s = j.getSession(c.utente, c.host, c.porta)
        s.setConfig("StrictHostKeyChecking", "yes")
        s.setConfig("PreferredAuthentications", "publickey")
        s.setConfig("server_host_key", "ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256")
        s.setConfig("kex", "diffie-hellman-group-exchange-sha256,diffie-hellman-group16-sha512,diffie-hellman-group18-sha512")
        s.setConfig("PubkeyAcceptedAlgorithms", "ecdsa-sha2-nistp256")
        s.setServerAliveInterval(20_000)
        return try {
            s.connect(15_000)
            val f = s.openChannel("sftp") as ChannelSftp
            f.connect(15_000)
            var d = ""
            for (parte in cartella.split('/')) { d = if (d.isEmpty()) parte else "$d/$parte"; try { f.mkdir(d) } catch (_: Exception) {} }
            val usati = HashSet<String>()
            for ((i, u) in clip.withIndex()) {
                val nome0 = cr.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                var nome = TascaDati.nomeFile(nome0 ?: "clip ${i + 1}.mp4")
                while (!usati.add(nome)) nome = "${i + 1}-$nome"
                val part = "$cartella/.$nome.part"
                val base = fatto
                cr.openInputStream(u)?.use { ins ->
                    f.put(ins, part, object : SftpProgressMonitor {
                        var qui = 0L
                        override fun init(op: Int, src: String?, dest: String?, max: Long) {}
                        override fun count(count: Long): Boolean { qui += count; avanza(base + qui, totale); return true }
                        override fun end() {}
                    }, ChannelSftp.OVERWRITE)
                } ?: throw IOException("can't read ${nome0 ?: "a video"}")
                try { f.rm("$cartella/$nome") } catch (_: Exception) {}
                f.rename(part, "$cartella/$nome")
                fatto = base + pesi[i]; n++
            }
            f.put(ByteArrayInputStream(ByteArray(0)), "$cartella/.pronto")
            f.disconnect()
            Esito(n, null)
        } catch (e: Exception) {
            Esito(n, "Upload stopped: ${e.message ?: e.javaClass.simpleName}")
        } finally { s.disconnect() }
    }
}
